package dev.mint.ledger

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

fun decimal(amount:Long)=BigDecimal.valueOf(amount,2).stripTrailingZeros().toPlainString()
fun money(amount:Long):String{
    val number=BigDecimal.valueOf(amount,2)
    return "৳"+String.format(Locale.US,if(amount%100==0L)"%,.0f" else "%,.2f",number)
}

fun calculate(input:String):Long {
    val text=input.trim().replace('×','*').replace('÷','/').replace('−','-')
    require(text.length in 1..80){"Enter an amount"}
    var index=0
    fun number():BigDecimal {
        val start=index
        while(index<text.length && (text[index].isDigit() || text[index]=='.'))index++
        val token=text.substring(start,index)
        require(token.isNotEmpty() && token.last()!='.'){"Finish the calculation"}
        val n=token.toBigDecimalOrNull() ?: error("Invalid number")
        require(n.scale()<=2){"Use at most two decimal places"}
        return n
    }
    fun product():BigDecimal{
        var a=number()
        while(index<text.length && text[index] in "*/"){
            val op=text[index++]
            val b=number()
            if(op=='/')require(b.signum()!=0){"Cannot divide by zero"}
            a=if(op=='*')a.multiply(b) else a.divide(b,16,RoundingMode.HALF_EVEN)
        }
        return a
    }
    var total=product()
    while(index<text.length){
        val op=text[index++]
        require(op in "+-"){"Invalid expression"}
        total=if(op=='+')total.add(product()) else total.subtract(product())
    }
    return total.setScale(2,RoundingMode.HALF_EVEN).movePointRight(2).longValueExact()
}

fun Form.entry():Entry{
    val amount=calculate(expression)
    val fee=if(base.type!=Type.TRANSFER || feeText.isBlank())0 else calculate(feeText)
    val parts=if(base.type==Type.EXPENSE && second!=null){
        require(second!=base.category){"Choose a different split category"}
        val share=calculate(secondAmount)
        require(share in 1 until amount){"Second share must be smaller than the purchase"}
        mapOf(requireNotNull(base.category) to amount-share,second to share)
    }else emptyMap()
    return base.copy(amount=amount,fee=fee,split=parts,tags=tagText.split(',').map{it.trim()}.filter{it.isNotBlank()}.toSet())
}
fun Entry.form():Form{
    val other=split.keys.firstOrNull{it!=category}
    return Form(this,decimal(amount),if(fee==0L)"" else decimal(fee),tags.joinToString(", "),other,other?.let{decimal(split.getValue(it))}.orEmpty())
}
