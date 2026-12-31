package dev.mint.ledger

import java.math.BigDecimal
import java.math.RoundingMode.HALF_EVEN
import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable data class Quote(val code:String,val day:Long,val rate:String)
@Serializable data class Exchange(
    val code:String,val original:String,val rate:String,val target:String,val received:String,val targetRate:String,
    val fee:String,val booked:Long,val bookedFee:Long,val source:String,val destination:String?
){
    fun description()="$code $original × $rate BDT"+(if(destination!=null)" → $target $received × $targetRate" else "")+
        if(fee.toBigDecimal().signum()!=0)" · fee $code $fee" else ""
}
@Serializable data class Currencies(
    val digits:Map<String,Int> = mapOf("BDT" to 2,"USD" to 2,"EUR" to 2,"JPY" to 0,"KWD" to 3),
    val reporting:String="BDT",val units:Map<String,String> = emptyMap(),val quotes:List<Quote> = emptyList()
){
    fun unit(account:String)=units[account]?:"BDT"
    fun rate(code:String,day:Long):String?{
        if(code=="BDT")return "1"
        val list=quotes.filter{it.code==code && it.day<=day}
        val last=list.maxOfOrNull{it.day}?:return null
        return list.last{it.day==last}.rate
    }
    fun add(q:Quote,precision:Int):Currencies{
        require(q.code.matches(Regex("[A-Z]{3,8}")) && q.code!="BDT" && precision in 0..6)
        require((digits[q.code]?:precision)==precision){"Existing currency precision is fixed"}
        validRate(q.rate)
        LocalDate.ofEpochDay(q.day)
        return copy(digits=digits+(q.code to precision),quotes=quotes+q)
    }
    fun convert(amount:Long,day:Long,code:String=reporting):Long?{
        if(amount==0L)return 0L
        val quote=rate(code,day)?:return null
        return BigDecimal.valueOf(amount,2).movePointRight(digits.getValue(code)).divide(validRate(quote),0,HALF_EVEN).longValueExact()
    }
    fun format(amount:Long,code:String=reporting)=if(code=="BDT")money(amount)
        else code+" "+BigDecimal.valueOf(amount,digits.getValue(code)).toPlainString()
}
private fun validRate(text:String):BigDecimal{
    require(text.matches(Regex("""\d{1,12}(?:\.\d{1,12})?"""))){"Use a positive decimal rate"}
    return text.toBigDecimal().also{require(it.signum()>0){"Rate required"}}
}
fun Book.denominate(account:String,code:String):Book{
    val a=account(account)
    require(code in fx.digits && !a.archived && a.opening==0L && history.none{account in it.legs()}){"Choose an unused account with zero opening balance"}
    return copy(fx=fx.copy(units=fx.units+(account to code)))
}
fun Book.nativeBalance(key:String):BigDecimal{
    if(fx.unit(key)=="BDT")return BigDecimal.valueOf(balances().getValue(key),2)
    return posted.filter{key in it.legs()}.fold(BigDecimal.ZERO){v,e->
        val x=requireNotNull(e.exchange)
        when{
            key==e.destination->v+x.received.toBigDecimal()
            e.type==Type.INCOME->v+x.original.toBigDecimal()
            else->v-x.original.toBigDecimal()-x.fee.toBigDecimal()
        }
    }
}
fun Book.valuation(key:String,day:Long=now().toLocalDate().toEpochDay()):Long?{
    val rate=fx.rate(fx.unit(key),day)?:return null
    return (nativeBalance(key)*validRate(rate)).movePointRight(2).setScale(0,HALF_EVEN).longValueExact()
}

@Serializable data class Foreign(
    val account:String,val code:String,val amount:String,val day:Long,val type:Type,val category:String?=null,
    val destination:String?=null,val rate:String="",val targetRate:String="",val fee:String="0",val note:String="",val minute:Int=720
)
fun Book.foreign(input:Foreign):Entry=with(input){
    val sourceUnit=fx.unit(account)
    val target=destination?.let{fx.unit(it)}?:"BDT"
    require(type in setOf(Type.EXPENSE,Type.INCOME,Type.TRANSFER) && (type==Type.TRANSFER)==(destination!=null))
    require(account!=destination && (sourceUnit==code || sourceUnit=="BDT" && destination==null))
    require(day<=now().toLocalDate().toEpochDay())
    fun price(c:String,s:String)=if(c=="BDT")BigDecimal.ONE else validRate(s.ifBlank{fx.rate(c,day)?:error("Missing $c rate")})
    fun read(s:String):BigDecimal{
        require(s.matches(Regex("""\d{1,14}(?:\.\d{1,6})?""")))
        return s.toBigDecimal().setScale(fx.digits.getValue(code))
    }
    val n=read(amount)
    val cost=read(fee.ifBlank{"0"})
    val r=price(code,rate)
    val t=if(destination!=null && code==target)r else price(target,targetRate)
    fun book(value:BigDecimal)=(value*r).movePointRight(2).setScale(0,HALF_EVEN).longValueExact()
    val value=book(n)
    val charge=book(cost)
    require(value>0 && (cost.signum()==0 || destination!=null && charge>0)){"Check amount, precision and transfer fee"}
    val received=if(code==target)n else BigDecimal.valueOf(value,2).divide(t,fx.digits.getValue(target),HALF_EVEN)
    require(received.signum()>0)
    val x=Exchange(code,n.toPlainString(),r.toPlainString(),target,received.toPlainString(),t.toPlainString(),
        cost.toPlainString(),value,charge,account,destination)
    Entry(account,type,value,day,minute,category,destination,charge,note=note,exchange=x)
}
internal fun Book.verifyCurrency(){
    require(fx.reporting in fx.digits && fx.digits["BDT"]==2)
    fx.units.forEach{(key,code)->require(code in fx.digits && (code=="BDT" || account(key).opening==0L))}
    val native=mutableMapOf<String,BigDecimal>()
    for(e in posted){
        val x=e.exchange
        if(x==null){
            require(e.legs().keys.all{fx.unit(it)=="BDT"}){"Use Currencies for foreign accounts"}
            continue
        }
        require(e.amount==x.booked && e.fee==x.bookedFee && e.account==x.source && e.destination==x.destination && !e.deducted){"Recreate the currency transaction to change its amounts"}
        if(fx.unit(e.account)!="BDT"){
            require(fx.unit(e.account)==x.code)
            val n=x.original.toBigDecimal()
            native[e.account]=(native[e.account]?:BigDecimal.ZERO)+(if(e.type==Type.INCOME)n else -n-x.fee.toBigDecimal())
        }
        e.destination?.let{key->
            require(fx.unit(key)==x.target)
            if(x.target!="BDT")native[key]=(native[key]?:BigDecimal.ZERO)+x.received.toBigDecimal()
        }
    }
    native.forEach{(key,n)->require(n.signum()>=0 || account(key).kind.liability){"Insufficient foreign funds"}}
}
