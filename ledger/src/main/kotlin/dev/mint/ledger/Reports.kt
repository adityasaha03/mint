package dev.mint.ledger

import java.io.ByteArrayOutputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import java.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.*

private fun String.xml()=filter{it>=' ' || it in "\t\r\n"}.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
private fun String.csvCell():String{
    val safe=if(trimStart{it.isWhitespace() || it=='\uFEFF'}.firstOrNull() in listOf('=','+','-','@','＝','＋','－','＠') || firstOrNull() in listOf('\t','\r','\n'))"'"+this else this
    return "\""+safe.replace("\"","\"\"")+"\""
}
fun Report.table():List<List<String>> = buildList{
    add(listOf("Mint report · not a backup",period,scope,currency))
    add(listOf("Total",total,"Comparison",comparison,previous,change))
    add(listOf("Income",income,"Expenses",expenses,"Savings / income",savings,"Average",average))
    add(listOf(basis,if(partial)"Incomplete period" else "Full period","Missing conversion rows",missing.toString()))
    add(listOf("Date","Type","Category","Account","Amount ($currency)","Original / FX","Fee (BDT)","Merchant","Note","Tags","Reference","Entry ID"))
    rows.forEach{add(listOf(it.day,it.type,it.title,it.account,it.amount,it.original,it.fee,it.merchant,it.note,it.tags,it.reference,it.id))}
    categories.forEach{add(listOf("Breakdown",it.name,it.value,it.share))}
    bars.forEach{add(listOf("Month",it.name,it.value))}
    add(listOf("Context · BDT · full balances, current plans and projected commitments outside filtered totals"))
    addAll(snapshot)
}
private fun Report.xlsx():ByteArray{
    val out=ByteArrayOutputStream()
    ZipOutputStream(out).use{z->
        fun put(name:String,data:String){z.putNextEntry(ZipEntry(name));z.write(data.toByteArray());z.closeEntry()}
        val rel="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val sheet="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        fun links(kind:String,path:String)="""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="$rel/$kind" Target="$path"/></Relationships>"""
        put("[Content_Types].xml","""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""")
        put("_rels/.rels",links("officeDocument","xl/workbook.xml"))
        put("xl/_rels/workbook.xml.rels",links("worksheet","worksheets/sheet1.xml"))
        put("xl/workbook.xml","""<workbook xmlns="$sheet" xmlns:r="$rel"><sheets><sheet name="Mint" sheetId="1" r:id="rId1"/></sheets></workbook>""")
        z.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
        val writer=z.bufferedWriter()
        writer.write("""<worksheet xmlns="$sheet"><cols><col min="1" max="12" width="48" customWidth="1"/></cols><sheetData>""")
        val data=table()
        require(data.size<=1048576)
        data.forEachIndexed{i,row->
            writer.write("<row r=\""+(i+1)+"\">")
            row.forEachIndexed{j,cell->
                require(cell.length<=32767){"Cell too long for Excel. Use CSV."}
                val pos=('A'+j).toString()+(i+1)
                writer.write("""<c r="$pos" t="inlineStr"><is><t xml:space="preserve">${cell.xml()}</t></is></c>""")
            }
            writer.write("</row>")
        }
        writer.write("</sheetData></worksheet>")
        writer.flush()
        z.closeEntry()
    }
    return out.toByteArray()
}
fun Report.printable()=buildString{
    append("""<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Mint report</title><style>
    @page{size:A4;margin:14mm}
    body{font:10pt/1.45 "Segoe UI","Nirmala UI","Noto Sans Bengali",sans-serif;font-variant-numeric:tabular-nums;color:#142823;overflow-wrap:anywhere;margin:0}
    h1{font-size:20pt;margin:0 0 6pt}h2{font-size:13pt;margin:14pt 0 6pt;break-after:avoid;page-break-after:avoid}
    article{border-top:1px solid #dce6e1;padding:6pt 0;break-inside:avoid;page-break-inside:avoid}
    p{white-space:pre-wrap;margin:3pt 0}.muted{color:#50645d;font-size:9pt}
    .bar-row{display:flex;align-items:center;gap:8pt;margin:3pt 0;break-inside:avoid;page-break-inside:avoid}
    .bar{display:inline-block;border-bottom:4px solid #006b50;margin:0 4pt}
    </style></head><body>""")
    fun p(vararg values:String){append("<p>"+values.joinToString(" · "){it.xml()}+"</p>")}
    append("<h1>Mint · "+total.xml()+"</h1>")
    p(period,scope,currency)
    p("Previous",comparison,previous,change,if(partial)"Partial period" else "Full period")
    p("Income",income,"Expenses",expenses,"Savings / income",savings,"Average",average)
    p(basis,"Missing conversion rows $missing","Report only · not a backup")
    bars.forEach{append("<div class=bar-row><span>"+it.name.xml()+"</span><span class=bar style='width:"+(kotlin.math.abs(it.weight)*40).toInt()+"%'></span><b>"+it.value.xml()+"</b></div>")}
    append("<h2>Breakdown</h2>")
    if(categories.isEmpty())append("<p class=muted>No category breakdown for this selection.</p>")
    else categories.forEach{p(it.name,it.value,it.share)}
    append("<h2>Posted activity</h2>")
    if(rows.isEmpty())append("<p class=muted>No posted activity for this selection.</p>")
    else rows.forEach{r->
        append("<article><b>"+r.amount.xml()+"</b> "+r.title.xml())
        p(r.day,r.type,r.account,r.original,"Fee "+r.fee)
        val details=listOf(r.merchant,r.note,r.tags,r.reference).filter{it.isNotBlank()}
        if(details.isNotEmpty())p(*details.toTypedArray())
        append("</article>")
    }
    append("<h2>Context · BDT</h2>")
    p("Full balances and current plans. Commitments are projections outside filtered totals.")
    snapshot.forEach{p(*it.toTypedArray())}
    append("</body></html>")
}
fun Report.output(format:String,password:String=""):ByteArray{
    val bytes=when(format){
        "csv"->table().joinToString("\r\n",prefix="\uFEFF"){row->row.joinToString(","){it.csvCell()}}.toByteArray()
        "xlsx"->xlsx()
        "html"->printable().toByteArray()
        else->error("Unknown report format")
    }
    if(password.isEmpty())return bytes
    require(password.length in 10..256){"Use a password of 10–256 characters"}
    val salt=ByteArray(16)
    val iv=ByteArray(12)
    SecureRandom().apply{nextBytes(salt);nextBytes(iv)}
    val spec=PBEKeySpec(password.toCharArray(),salt,600000,256)
    val key=try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}finally{spec.clearPassword()}
    val cipher=Cipher.getInstance("AES/GCM/NoPadding")
    try{cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,iv))}finally{key.fill(0)}
    val data=Base64.getEncoder().encodeToString(salt+iv+cipher.doFinal(bytes))
    return """<!doctype html><meta charset=utf-8><title>Mint protected report</title>
    <h1>Mint protected report</h1><p>Open locally in a desktop browser. This report cannot restore a ledger.</p>
    <form><input type=password autocomplete=off required><button>Unlock and download $format</button></form>
    <output></output><script>
    document.querySelector('form').onsubmit=async function(e){
      e.preventDefault()
      const field=document.querySelector('input'),info=document.querySelector('output')
      try{
        const bytes=Uint8Array.from(atob('$data'),c=>c.charCodeAt(0))
        const raw=await crypto.subtle.importKey('raw',new TextEncoder().encode(field.value),'PBKDF2',false,['deriveKey'])
        field.value=''
        const key=await crypto.subtle.deriveKey({name:'PBKDF2',hash:'SHA-256',iterations:600000,salt:bytes.slice(0,16)},raw,{name:'AES-GCM',length:256},false,['decrypt'])
        const data=await crypto.subtle.decrypt({name:'AES-GCM',iv:bytes.slice(16,28)},key,bytes.slice(28))
        const a=document.createElement('a')
        a.href=URL.createObjectURL(new Blob([data]))
        a.download='Mint.$format'
        a.click()
        info.textContent='Decrypted copy downloaded without protection.'
      }catch{info.textContent='Check your password, file or browser.'}
    }
    </script>""".toByteArray()
}
