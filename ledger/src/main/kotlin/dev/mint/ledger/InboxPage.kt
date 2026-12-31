package dev.mint.ledger

data class Header(val id:Long,val sender:String,val received:Long)
data class Scan(val book:Book,val more:Boolean,val last:Long)
data class Scope(val from:Long,val until:Long,val after:Long,val historic:Boolean)

fun Book.scope(from:Long?=null,until:Long,after:Long=0):Scope?{
    val active=inbox.services.filter{it.mode!=Intake.OFF}
    if(active.isEmpty())return null
    if(from!=null){
        require(until>=from && until-from<31L*86400000)
        return Scope(from,until,after,true)
    }
    return Scope(active.minOf{it.since},until,active.minOf{inbox.cursors[it.id]?:0},false)
}

// At most 150 rows are consumed. Request one extra header to signal the next page.
// Failed reads abort this immutable operation so the cursor never moves past an error.
fun Book.readPage(scope:Scope,headers:List<Header>,body:(Long)->String):Scan{
    require(headers.size<=151 && headers.zipWithNext().all{it.first.id<it.second.id})
    val active=inbox.services.filter{it.mode!=Intake.OFF}
    var next=this
    var last=scope.after
    for(h in headers.take(150)){
        require(h.id>last && h.received in scope.from..scope.until)
        last=h.id
        val matches=active.filter{it.accepts(h.sender,Channel.SMS) &&
            (scope.historic || (h.received>=it.since && h.id>(inbox.cursors[it.id]?:0)))}
        if(matches.isEmpty())continue
        val s=interpret(h.sender,body(h.id),h.received)?:continue
        if(matches.none{it.id==s.service})continue
        next=next.intake(s.copy(fingerprint=s.fingerprint+"#"+h.id))
    }
    if(!scope.historic && last>scope.after){
        val cursors=inbox.cursors.toMutableMap()
        active.forEach{cursors[it.id]=maxOf(last,cursors[it.id]?:0)}
        next=next.copy(inbox=next.inbox.copy(cursors=cursors))
    }
    return Scan(next,headers.size>150,last)
}
