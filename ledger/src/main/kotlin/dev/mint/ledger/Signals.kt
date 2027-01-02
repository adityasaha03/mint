package dev.mint.ledger

import dev.mint.ledger.smsparse.*
import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.time.*
import java.security.MessageDigest

enum class Intake { OFF, SUGGEST, AUTOMATIC }
enum class Channel { SMS, NOTIFICATION, SHARED }
enum class Review { PENDING, IGNORED, POSTED, LINKED, AUTO, UNDONE }

@Serializable data class Service(
    val name:String,val aliases:String,val account:String?,val mode:Intake=Intake.SUGGEST,
    val include:String="",val exclude:String="",val app:String="",val suffix:String="",
    val id:String=id(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.ALWAYS)
    val since:Long=System.currentTimeMillis()
)
@Serializable data class PatternRule(
    val service:String,val keyword:String,val category:String,val min:Long=0,val max:Long=Long.MAX_VALUE,
    val priority:Int=0,val trusted:Boolean=false,val tag:String="",val id:String=id(),val template:String=""
)
@Serializable data class Learned(val category:String,val tags:Set<String>)
@Serializable data class Signal(
    val service:String,val label:String,val account:String?,val type:Type?,val amount:Long?,
    val fee:Long,val balance:Long?,val currency:String,val merchant:String,val external:String,
    val reference:String,val day:Long,val minute:Int,val inferredTime:Boolean,val uncertain:Boolean,
    val channels:Set<Channel>,val fingerprint:String,val category:String?=null,val tags:Set<String> = emptySet(),
    val basis:String="Review",val state:Review=Review.PENDING,val link:String?=null,
    val feeEntry:String?=null,val id:String=id(),val suffix:String="",val other:String?=null
)
@Serializable data class Inbox(
    val services:List<Service> = emptyList(),val patterns:List<PatternRule> = emptyList(),
    val learned:Map<String,Learned> = emptyMap(),val items:List<Signal> = emptyList(),
    val cursors:Map<String,Long> = emptyMap()
){
    val pending get()=items.count{it.state==Review.PENDING}
    fun service(s:Service):Inbox{
        require(s.name.isNotBlank() && s.name.length<=60 && s.aliases.length<=300)
        require(s.aliases.split(',').all{senderKey(it).isNotBlank()})
        require(s.suffix.matches(Regex("[0-9]{0,6}")))
        require(s.app.isBlank() || s.app.matches(Regex("[a-zA-Z0-9_.]+")))
        val previous=services.find{it.id==s.id}
        val changed=previous?.copy(mode=s.mode,since=s.since)!=s || previous.mode==Intake.OFF
        return copy(services=services.filterNot{it.id==s.id}+s,
            patterns=if(changed)patterns.filterNot{it.service==s.id} else patterns,
            cursors=if(changed)cursors-s.id else cursors)
    }
    fun pattern(p:PatternRule):Inbox{
        require(p.keyword.isNotBlank() && p.keyword.length<=80 && p.min>=0 && p.max>=p.min)
        require(services.any{it.id==p.service})
        require(p.template.isBlank() || (p.template.length<=120 && p.template.split("{amount}").size==2)){"Use one {amount} placeholder"}
        return copy(patterns=patterns.filterNot{it.id==p.id}+p)
    }
}
fun digits(value:String)=value.map{if(it in '০'..'৯')'0'+(it-'০') else it}.joinToString("")
fun senderKey(value:String):String{
    val v=digits(value).lowercase().replace(Regex("[ ()+-]"),"")
    return if(v.matches(Regex("(00)?8801[0-9]{9}"))) "0"+v.takeLast(10) else v
}
fun Service.accepts(sender:String,channel:Channel)=mode!=Intake.OFF && when(channel){
    Channel.NOTIFICATION->app.isNotBlank() && sender==app
    else->aliases.split(',').any{senderKey(it)==senderKey(sender)}
}
fun dhakaTime(ms:Long)=LocalDateTime.ofInstant(Instant.ofEpochMilli(ms),ZoneId.of("Asia/Dhaka"))
private fun digest(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){"%02x".format(it)}
private val reject=Regex("""(?i)\b(otp|pin|passcode|password|verification|verify|security code|one.time|code|failed|declined|unsuccessful|pending|processing|request(ed)?|offer|promo\w*|discount|win|bonus|cashback|eligible|limit|loan offer|up to|not successful|could not|cancelled|expires?)\b|ওটিপি|পিন|কোড|ব্যর্থ|অফার|ছাড়|যাচাই""")
private val outgoing=Regex("""(?i)\b(payment|paid|sent|send money|debited|purchase|spent|withdrawn|cash out|cash-out|withdrawal|transferred)\b|পেমেন্ট|প্রদান|ডেবিট|পাঠিয়েছেন""")
private val incoming=Regex("""(?i)\b(received|credited|cash in|cash-in|deposit)\b|ক্রেডিট|পেয়েছেন""")
private val reversal=Regex("""(?i)refund|revers|ফেরত""")
private val moneyToken=Regex("""(?i)(balance|bal|available balance|fee|charge|চার্জ|ব্যালেন্স)?\s*[:=]?\s*(BDT|Tk\.?|৳|টাকা|USD|EUR|INR|GBP|[$])\s*[:=]?\s*([0-9][0-9,]*(?:\.[0-9]+)?)""")
private fun parseNumber(s:String):Long?{
    if(!s.matches(Regex("""(?:\d+|\d{1,3}(?:,\d{3})+|\d{1,2}(?:,\d{2})+,\d{3})(?:\.\d{1,2})?""")))return null
    return runCatching{s.replace(",","").toBigDecimal().movePointRight(2).longValueExact()}.getOrNull()
}
private fun String.field(regex:String)=Regex(regex,RegexOption.IGNORE_CASE).find(this)?.groupValues?.get(1).orEmpty()
private fun String.words()=split(',').map{it.trim()}.filter{it.isNotEmpty()}
fun Signal.memoryKey()=listOf(service,account,type,merchant.trim().lowercase()).joinToString("|")

fun providerKeyFor(serviceName:String):ProviderKey{
    val n=serviceName.trim().lowercase()
    return when{
        "one bank" in n || "onebank" in n || "ok wallet" in n -> ProviderKey.ONE_BANK
        "bkash" in n -> ProviderKey.BKASH
        "nagad" in n -> ProviderKey.NAGAD
        "rocket" in n -> ProviderKey.ROCKET
        "upay" in n -> ProviderKey.UPAY
        "dbbl" in n || "dutch-bangla" in n || "dutch bangla" in n -> ProviderKey.DBBL
        "city bank" in n || "citybank" in n || "citytouch" in n -> ProviderKey.CITY_BANK
        "brac" in n || "astha" in n -> ProviderKey.BRAC_BANK
        "eastern" in n || n=="ebl" -> ProviderKey.EASTERN_BANK
        "islami" in n || n=="ibbl" || "cellfin" in n -> ProviderKey.ISLAMI_BANK
        else -> ProviderKey.GENERIC
    }
}

private fun BigDecimal.toMinorOrNull():Long? =
    runCatching{this.movePointRight(2).longValueExact()}.getOrNull()

// Raw text is transient. Only constrained fields can leave this function.
fun Book.interpret(sender:String,body:String,received:Long,channel:Channel=Channel.SMS):Signal?{
    if(body.length !in 1..4096)return null
    val candidates=inbox.services.filter{it.accepts(sender,channel)}
    if(candidates.isEmpty())return null
    val text=digits(body).replace(Regex("\\s+")," ").trim()
    if(reject.containsMatchIn(text) || Regex("""(?i)\bo[. -]*t[. -]*p\d*|pass[ -]?word|অফার|ও[ .-]*টি[ .-]*পি|not (?:completed|processed|successful)|unsuccessful|do not share|never share|does not|invalid|cancelled|canceled""").containsMatchIn(text))return null
    val fallbackSuffix=text.field("""\b(?:a/c|acct|account|card)\s*[:#-]?\s*[*x-]*(\d{2,18})\b""").takeLast(6)
    val allowed=candidates.filter{s->
        !s.exclude.words().any{text.contains(it,true)} &&
            (s.include.isBlank() || s.include.words().any{text.contains(it,true)}) &&
            (s.suffix.isEmpty() || fallbackSuffix.isEmpty() || fallbackSuffix.endsWith(s.suffix))
    }
    val service=allowed.firstOrNull()?:return null
    val providerKey=providerKeyFor(service.name)
    val parsed=SmsParser.parse(SmsInput(providerKey,sender,body,received,ZoneId.of("Asia/Dhaka")))
    if(parsed.classification==SmsClassification.IGNORED || parsed.classification==SmsClassification.UNSUPPORTED)return null

    val suffix=(parsed.maskedAccountHint ?: fallbackSuffix).takeLast(6)
    val mapped=allowed.size==1 && (service.suffix.isEmpty() || suffix.endsWith(service.suffix))
    val account=service.account?.takeIf{a->mapped && accounts.any{it.id==a && !it.archived}}

    val amount=parsed.amount?.toMinorOrNull()?.takeIf{it>0}
    val feeMinor=parsed.fee?.toMinorOrNull()?.takeIf{it>=0}
    val invalidFee=parsed.fee!=null && feeMinor==null
    val fee=feeMinor?:0L
    val balanceMinor=parsed.balance?.toMinorOrNull()
    val invalidBalance=parsed.balance!=null && balanceMinor==null
    val balance=balanceMinor
    val currency=parsed.currency?:"BDT"
    val cashout=parsed.eventKind==SmsEventKind.WITHDRAWAL
    val type=when(parsed.eventKind){
        SmsEventKind.REFUND,SmsEventKind.REVERSAL->Type.REFUND
        SmsEventKind.WITHDRAWAL,SmsEventKind.TRANSFER_OUT->Type.TRANSFER
        SmsEventKind.TRANSFER_IN,SmsEventKind.CREDIT,SmsEventKind.DEPOSIT->Type.INCOME
        SmsEventKind.DEBIT,SmsEventKind.PURCHASE,SmsEventKind.MERCHANT_PAYMENT,SmsEventKind.CHARGE->Type.EXPENSE
        null->null
    }
    val merchant=parsed.merchant.orEmpty().take(64)
    val external=parsed.transactionId.orEmpty().uppercase()
    val ref=parsed.reference.orEmpty()

    val hasExactMessageTime=parsed.timeProvenance==TimeProvenance.MESSAGE_DATE_AND_TIME &&
        parsed.localDate!=null && parsed.localTime!=null &&
        parsed.reasonCode!=SmsReasonCode.AMBIGUOUS_CONFLICTING_TIME
    val parsedAt=if(hasExactMessageTime)LocalDateTime.of(parsed.localDate,parsed.localTime) else null
    val validTime=parsedAt?.takeIf{it.year>=1970 && it<=dhakaTime(received).plusMinutes(5)}
    val at=validTime?:dhakaTime(received)
    val day=at.toLocalDate().toEpochDay()
    val minute=at.hour*60+at.minute
    val stampKey=if(validTime!=null)"${validTime.toLocalDate()} ${validTime.toLocalTime()}" else (received/60000).toString()
    val key=digest(listOf(senderKey(sender),text,stampKey).joinToString("|"))

    // Generic fallback and experimental unverified formats stay strictly review-only
    // even when they match a trusted merchant rule.
    val genericOrUnverified=parsed.uncertain ||
        parsed.matcherKind!=MatcherKind.PROVIDER_SPECIFIC ||
        parsed.reasonCode==SmsReasonCode.MATCHED_GENERIC_FALLBACK
    val uncertain=account==null || type==null || amount==null || currency!="BDT" ||
        genericOrUnverified || invalidFee || invalidBalance ||
        parsed.classification!=SmsClassification.CANDIDATE ||
        validTime==null || at>dhakaTime(received).plusMinutes(5)
    val defaultBasis=when{
        invalidFee->"Unrepresentable fee (${parsed.fee}) · review required"
        invalidBalance->"Unrepresentable balance · review required"
        genericOrUnverified->"Review · unverified format"
        else->"Review"
    }
    val s=Signal(service.id,service.name,account,type,amount,fee,balance,currency,merchant,external,ref,day,minute,
        validTime==null,uncertain,setOf(channel),key,basis=defaultBasis,suffix=suffix,
        other=if(cashout)accounts.singleOrNull{it.kind==Kind.CASH && !it.archived}?.id else null)
    val valid=categories.filter{!it.archived && it.type==type}
    val amountToken=moneyToken.findAll(text).firstOrNull{it.groupValues[1].isEmpty()}?.groupValues?.get(3)
    fun templateMatches(p:PatternRule):Boolean{
        if(p.template.isBlank())return true
        val value=amountToken?:return false
        val expected=p.template.replace("{amount}",value)
        return text.contains(expected,true)
    }
    val rules=inbox.patterns.filter{p->p.service==service.id && amount!=null && amount in p.min..p.max &&
        templateMatches(p) && text.contains(p.keyword,true) && valid.any{it.id==p.category}}.sortedByDescending{it.priority}
    val best=rules.firstOrNull()
    val history=inbox.learned[s.memoryKey()]?.takeIf{merchant.isNotEmpty() && valid.any{c->c.id==it.category}}
    // All current provider profiles are experimental/unverified until validated against real redacted alerts,
    // so automatic posting remains disabled for generic/unverified patterns and invalid/uncertain fields.
    val trusted=false
    val feeNote=if(invalidFee)" · unrepresentable fee (${parsed.fee})" else ""
    return when{
        best!=null->s.copy(category=best.category,tags=setOf(best.tag).filter{it.isNotBlank()}.toSet(),
            basis=(if(trusted)"Trusted rule" else if(rules.size>1)"Overlapping rules" else "Rule")+feeNote)
        history!=null->s.copy(category=history.category,tags=history.tags,basis="Merchant history"+feeNote)
        else->s
    }
}

fun Book.quickDraft(input:String,today:LocalDate=now().toLocalDate()):Form{
    val parsed=requireNotNull(Regex("""(?i)^(.+?)\s+(\d+(?:\.\d{1,2})?)( yesterday)?$""").matchEntire(digits(input.trim()))){"Try coffee 120"}
    val name=parsed.groupValues[1]
    val type=if(name.lowercase() in listOf("salary","income","tuition income"))Type.INCOME else Type.EXPENSE
    val day=if(parsed.groupValues[3].isEmpty())today else today.minusDays(1)
    val a=accounts.filterNot{it.archived}.let{list->list.find{it.id==lastAccount}?:list.first()}
    val n=parsed.groupValues[2]
    return Form(Entry(a.id,type,calculate(n),day.toEpochDay(),720,note=name),expression=n)
}
