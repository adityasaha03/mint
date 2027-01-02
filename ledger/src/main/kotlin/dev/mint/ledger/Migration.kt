package dev.mint.ledger

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Base64
import java.security.MessageDigest

@Serializable data class ImportRequest(
    val data:String,val source:String="Generic",val dates:String="ISO",
    val mapping:String="",val skip:Set<Int> = emptySet(),val distinct:Set<Int> = emptySet(),
    val sheet:String=""
)
@Serializable data class ImportReview(
    val sequence:Long,val accepted:Int,val linked:Int,val skipped:Int,val issues:Map<Int,String>,
    val balances:List<String>,val details:List<String>,val headers:List<String>,
    val sheets:List<String> = emptyList(),val selectedSheet:String=""
)
class StagedImport(val review:ImportReview,private val next:Book){
    fun confirm(sequence:Long):Book{
        require(sequence==review.sequence && review.issues.isEmpty() && review.accepted>0){"Refresh and resolve all rows first"}
        return next.verified()
    }
}

private val fields=mapOf(
    "date" to "date|transaction date|day","time" to "time","account" to "account|accounts|wallet|from account",
    "type" to "type|income/expense|transaction type","amount" to "amount|bdt|amount (bdt)",
    "category" to "category|categories","child" to "subcategory|sub-category|sub category",
    "to" to "to|to account|destination","fee" to "fee|charge","currency" to "currency|currency code",
    "reference" to "reference|trxid|transaction id|id","merchant" to "merchant|payee",
    "note" to "note|notes|memo|description","tags" to "tags|tag","kind" to "kind|account type"
)
private fun digest(parts:List<String>):String{
    val data=parts.joinToString(""){it.length.toString()+"#"+it}
    return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(data.toByteArray()))
}
fun Book.stageImport(input:ImportRequest):StagedImport{
    require(input.source in setOf("Generic","Money Manager","Shonchoy"))
    val read=ImportFile.read(Base64.getDecoder().decode(input.data),input.sheet)
    if(read.selectionRequired){
        return StagedImport(
            ImportReview(
                sequence,0,0,0,
                mapOf(0 to "Select a worksheet: "+read.sheets.joinToString(", ")),
                emptyList(),emptyList(),emptyList(),
                sheets=read.sheets,selectedSheet=""
            ),
            this
        )
    }
    val table=read.rows
    require(table.size>=2){"A header and data rows are required"}
    val headers=table.first().map{it.lowercase()}
    require(headers.distinct().size==headers.size && "" !in headers){"Use unique named columns"}
    val custom=input.mapping.lines().filter{it.isNotBlank()}.map{
        val pair=it.lowercase().split('=',limit=2).map(String::trim)
        require(pair.size==2 && pair[0] in headers && pair[1] in fields){"Use one Header=field mapping per line"}
        pair[0] to pair[1]
    }.toMap()
    val mapped=headers.map{h->custom[h]?:fields.entries.firstOrNull{h in it.value.split('|')}?.key}
    require(mapped.filterNotNull().distinct().size==mapped.filterNotNull().size){"Two columns map to the same field"}
    require(mapped.containsAll(listOf("date","type","account","amount"))){"Map date, type, account and amount"}
    val format=when(input.dates){
        "DMY"->"d/M/uuuu";"MDY"->"M/d/uuuu";"ISO"->"uuuu-MM-dd";else->error("Choose a date order")
    }
    val formatter=DateTimeFormatter.ofPattern(format).withResolverStyle(ResolverStyle.STRICT)
    val errors=linkedMapOf<Int,String>()
    val details=mutableListOf<String>()
    var b=this
    var linked=0
    var accepted=0
    var skipped=0
    val seen=mutableMapOf<String,Int>()
    val records=mutableListOf<Triple<Long,Int,Map<String,String>>>()
    table.drop(1).forEachIndexed{i,row->
        val n=i+2
        if(row.size!=headers.size){if(n in input.skip)skipped++ else errors[n]="Check column count";return@forEachIndexed}
        val raw=mapped.indices.filter{mapped[it]!=null}.associate{mapped[it]!! to row[it]}
        val fingerprint=digest(listOf(input.source)+raw.toSortedMap().flatMap{listOf(it.key,it.value)})
        val occurrence=seen.getOrDefault(fingerprint,0)+1
        seen[fingerprint]=occurrence
        if(n in input.skip){skipped++;return@forEachIndexed}
        val unknown=headers.indices.filter{mapped[it]==null && row[it].isNotEmpty()}
        if(unknown.isNotEmpty()){errors[n]="Unmapped "+unknown.joinToString{headers[it]};return@forEachIndexed}
        val key=if(raw["reference"].isNullOrEmpty())"$fingerprint-$occurrence"
            else digest(listOf(input.source,raw.getValue("account"),raw.getValue("reference")))
        if(key in imported){
            if(imported[key]==fingerprint)linked++ else errors[n]="Reference already imported with different data"
            return@forEachIndexed
        }
        val stamp=raw.getValue("date").replace('T',' ')
        val date=runCatching{LocalDate.parse(stamp.substringBefore(' '),formatter)}.getOrNull()
        if(date==null || date>now().toLocalDate()){errors[n]="Check date and selected order";return@forEachIndexed}
        records+=Triple(date.toEpochDay(),n,raw+mapOf("_id" to key,"_hash" to fingerprint,"_time" to stamp.substringAfter(' ',"")))
    }
    for((day,n,row) in records.sortedWith(compareBy({it.third["type"]?.lowercase()!="opening"},{it.first},{it.second}))){
        fun field(k:String)=row[k].orEmpty()
        fun amount(k:String):Long{
            val raw=digits(field(k)).trim()
            val foreign=Regex("""(?i)\b(USD|EUR|GBP|INR|JPY|AED|SAR|SGD|AUD|CAD|CHF|CNY|KWD)\b|\$""").find(raw)?.value
            require(foreign==null){"Convert foreign $k ($foreign) separately"}
            val v=raw.replace(Regex("""^(?i)(BDT|Tk\.?|৳|টাকা)\s*"""),"")
                .replace(Regex("""\s*(?i)(BDT|Tk\.?|৳|টাকা)$"""),"").trim()
            require(Regex("-?(?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)(?:[.][0-9]{1,2})?").matches(v)){"Invalid BDT $k"}
            return v.replace(",","").toBigDecimal().movePointRight(2).longValueExact()
        }
        try{
            val key=field("_id")
            require(key !in b.imported){"Duplicate reference in file"}
            require(field("currency").uppercase() in setOf("","BDT","৳")){"Convert foreign amounts separately"}
            val name=field("account")
            val value=amount("amount")
            val type=field("type").lowercase()
            val opening=type=="opening"
            val a=b.accounts.singleOrNull{it.name.equals(name,true)}
            fun only(vararg keys:String){
                val extra=row.keys.filter{!it.startsWith("_") && it !in keys && it !in listOf("account","amount","type","date","currency","reference") && field(it).isNotEmpty()}
                require(extra.isEmpty()){"Unexpected "+extra.joinToString()}
            }
            val candidate=if(opening){
                only("kind")
                require(a==null && name.isNotEmpty()){"Opening requires a new account"}
                val kind=Kind.valueOf(field("kind").uppercase())
                require(if(kind.liability)value<=0 else value>=0){"Use signed balances, negative for debt"}
                b.save(Account(name,kind,value,day))
            }else{
                require(a!=null && !a.archived && b.fx.unit(a.id)=="BDT"){"Choose an active BDT account or supply an Opening row"}
                val t=when(type){
                    "income","credit"->Type.INCOME
                    "expense","debit"->Type.EXPENSE
                    "transfer"->Type.TRANSFER
                    else->error("Unsupported type. Resolve linked records separately")
                }
                require(field("_time").isEmpty() || field("time").isEmpty()){"Conflicting times"}
                val time=LocalTime.parse(field("time").ifBlank{field("_time")}.ifBlank{"12:00"})
                require(time.second==0 && time.nano==0){"Use minute precision"}
                val transfer=t==Type.TRANSFER
                require(value>0 && field("kind").isBlank()){"Use positive amounts and set kind on openings only"}
                require(if(transfer)field("category").isEmpty() && field("child").isEmpty() else field("to").isEmpty() && field("fee") in listOf("","0","0.00")){"Check transfer fields and fees"}
                val dest=if(transfer)b.accounts.singleOrNull{it.name.equals(field("to"),true)}?.id?:error("Unknown destination") else null
                val label=field("category")+field("child").let{if(it.isEmpty())"" else " › $it"}
                val cat=if(transfer)null else b.categories.singleOrNull{it.type==t && b.label(it.id).equals(label,true)}?.id?:error("Create or map category $label first")
                val entry=Entry(a.id,t,value,day,time.toSecondOfDay()/60,cat,dest,if(field("fee").isEmpty())0 else amount("fee"),
                    merchant=field("merchant"),reference=field("reference"),note=field("note"),tags=field("tags").split(',').toSet())
                if(n !in input.distinct)require(b.posted.none{it.account==a.id && (
                    (it.day==day && it.amount==value && it.type==t) || (entry.reference.isNotBlank() && entry.reference==it.reference))}){"Possible duplicate. Skip or mark distinct"}
                b.post(entry)
            }
            b=candidate.copy(imported=candidate.imported+(key to field("_hash")))
            details+="#$n · "+LocalDate.ofEpochDay(day)+" · $name · $type · "+money(value)+" · "+field("category")+field("to")
            accepted++
        }catch(e:Exception){errors[n]=e.message?.take(160)?:"Invalid row"}
    }
    val before=balances()
    val after=b.balances()
    val summary=b.accounts.map{it.name+" · "+money(before[it.id]?:0)+" → "+money(after.getValue(it.id))}
    return StagedImport(ImportReview(sequence,accepted,linked,skipped,errors,summary,details,headers,read.sheets,read.selectedSheet),b)
}
