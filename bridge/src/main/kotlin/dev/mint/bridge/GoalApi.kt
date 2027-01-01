package dev.mint.bridge

import dev.mint.ledger.*
import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable internal data class GoalInfo(
    val id:String,val name:String,val account:String,val target:String,val saved:String,val free:String,
    val deadline:String?,val monthly:String,val next:String?,val needed:String?,val finish:String?,
    val paused:Boolean,val cancelled:Boolean,val funding:String?,val history:List<String>
)
internal fun Book.goalInfo():List<GoalInfo> = goals.map{g->
    GoalInfo(g.id,g.name,g.account,decimal(g.target),decimal(g.saved),decimal(available(g.account)),
        g.deadline?.let{LocalDate.ofEpochDay(it).toString()},decimal(g.monthly),g.next?.let{LocalDate.ofEpochDay(it).toString()},
        g.needed(now().toLocalDate())?.let{decimal(it)},g.finish()?.toString(),g.paused,g.cancelled,g.funding,
        g.moves.asReversed().map{LocalDate.ofEpochDay(it.day).toString()+" · "+account(it.account).name+" · "+it.note+" "+money(it.delta)})
}
