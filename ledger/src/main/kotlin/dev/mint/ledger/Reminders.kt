package dev.mint.ledger

import java.time.LocalDate

enum class NoticeKind { PAYMENTS, SUBSCRIPTIONS, CARDS, INSTALLMENTS, BANK, BUDGET, SAVINGS, LOANS, SMS, SUMMARY }
data class Notice(val kind:NoticeKind,val key:String,val label:String)

fun Book.reminders(today:LocalDate=now().toLocalDate()):List<Notice> = buildList {
    if(display.monthly){
        val end=today.withDayOfMonth(1)
        val start=end.minusMonths(1)
        val rows=posted.filter{it.date>=start && it.date<end}
        if(rows.isNotEmpty())add(Notice(NoticeKind.SUMMARY,"summary/"+start,start.month.name.lowercase().replaceFirstChar{it.uppercase()}+" · surplus "+display.amount(rows.totals().surplus)))
    }
    if(inbox.pending>0)add(Notice(NoticeKind.SMS,"sms/"+inbox.pending,"Review SMS · "+inbox.pending))
    val through=today.plusDays(3).toEpochDay()
    rules.filter{!it.paused && !it.cancelled}.forEach{r->
        val kind=if(r.subscription)NoticeKind.SUBSCRIPTIONS else NoticeKind.PAYMENTS
        dues.filter{it.rule==r.id && it.waiting}.forEach{d->
            if(matches(r,d.day).isEmpty())add(Notice(kind,d.key,r.name+" · "+LocalDate.ofEpochDay(d.day)))
        }
        r.next()?.let{date->
            val day=date.toEpochDay()
            val upcoming=r.renewalNotice(today)
            if(upcoming!=null && r.exceptions[day]!=0L && matches(r,day).isEmpty())
                add(Notice(kind,r.id+"/"+day+"/upcoming",r.name+" · "+upcoming))
        }
    }
    cards.forEach{c->
        val bill=cardView(c.account,today.atTime(23,59)).reviews.firstOrNull()
        if(bill!=null && bill.remaining>0 && bill.statement.due<=through)
            add(Notice(NoticeKind.CARDS,c.account+"/"+bill.statement.day,account(c.account).name+" · card due "+LocalDate.ofEpochDay(bill.statement.due)))
    }
    installments.forEach{i->
        progress(i).upcoming.firstOrNull()?.let{d->
            if(d.date.toEpochDay()<=through)add(Notice(NoticeKind.INSTALLMENTS,i.purchase+"/"+d.date,"Installment · "+d.date))
        }
    }
    budgets.forEach{p->
        val summary=budgetPeriod(p,today.toEpochDay())
        if(summary?.warning==true)add(Notice(NoticeKind.BUDGET,p.id+"/"+summary.start,
            (p.category?.let{label(it)}?:"Overall")+" · budget threshold reached"))
    }
    goals.filter{!it.cancelled && !it.paused && it.left>0}.forEach{g->
        if((g.next?:Long.MAX_VALUE)<=today.toEpochDay() || (g.deadline?:Long.MAX_VALUE)<=through)
            add(Notice(NoticeKind.SAVINGS,g.id+"/"+g.next,g.name+" · review savings progress"))
    }
    loans.filter{it.remaining>0 && it.due!=null && it.due<=through}.forEach{l->
        add(Notice(NoticeKind.LOANS,l.id,l.person+" · "+(if(l.lent)"receivable" else "repayment")+" due "+LocalDate.ofEpochDay(requireNotNull(l.due))))
    }
    bankEvents.filter{it.pending}.forEach{e->
        add(Notice(NoticeKind.BANK,e.key,agreements.single{it.id==e.plan}.name+" · review "+LocalDate.ofEpochDay(e.day)))
    }
}
fun inQuietHours(hour:Int,start:Int,end:Int)=when{
    start==end->false
    start<end->hour in start until end
    else->hour>=start || hour<end
}
