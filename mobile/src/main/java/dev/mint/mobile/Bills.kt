package dev.mint.mobile

import androidx.compose.material3.*
import androidx.compose.runtime.*
import dev.mint.ledger.*

private data class Participant(val name:String,val paid:String="0",val weight:String="1")

@Composable fun Bills(vm:MintModel,b:Book,move:(String)->Unit){
    var create by remember{mutableStateOf(false)}
    val today=now().toLocalDate().toEpochDay()
    Sheet({move("")}){
        Heading("Shared bills")
        if(create){
            TextButton({create=false}){Text("All bills")}
            NewBill(vm,b,today){create=false}
        }else{
            Button({create=true},full){Text("Split a bill")}
            TextButton({move("loans")}){Text("Settle my balances in Personal loans")}
            b.bills.asReversed().forEach{bill->key(bill.id,b.sequence){
                var expanded by remember{mutableStateOf(false)}
                HorizontalDivider()
                PairRow(bill.name,money(bill.total)){expanded=!expanded}
                Small(bill.group.ifBlank{"One-off"}+" · "+bill.day.date().pretty())
                TextButton({expanded=!expanded}){Text("Allocation and payments")}
                if(expanded){
                    var summary by remember{mutableStateOf(false)}
                    TextButton({summary=!summary}){Text(if(summary)"Hide summary" else "Settlement summary")}
                    if(summary)androidx.compose.foundation.text.selection.SelectionContainer{Text(b.settlementSummary(bill))}
                    bill.parts.forEachIndexed{i,p->Small(p.name+" paid "+money(p.paid)+" · share "+money(bill.shares[i]))}
                    bill.debts.forEach{edge->
                        val left=edge.remaining(b)
                        PairRow(edge.from+" → "+edge.to,if(left==0L)"Settled" else money(left))
                        if(edge.loan==null && left>0){
                            var amount by remember{mutableStateOf(decimal(left))}
                            Field("Payment between other members",amount){amount=it}
                            TextButton({vm.change({it.recordPeer(bill,edge,calculate(amount),today)})}){Text("Record peer payment")}
                        }
                    }
                    bill.refunds.forEach{Small("Refund "+money(it.amount)+" · my share "+money(it.owner))}
                    if(bill.refundable>0){
                        var refund by remember{mutableStateOf("")}
                        Field("Refund received by me",refund){refund=it}
                        Small("Credits the original account and records what you owe the others. Previous settlements stay unchanged.")
                        Button({vm.change({it.refundBill(bill,calculate(refund),today)})},enabled=!vm.busy){Text("Record refund")}
                    }
                }
            }}
        }
        if(vm.error.isNotBlank())Small(vm.error)
    }
}

@Composable private fun NewBill(vm:MintModel,b:Book,today:Long,done:()->Unit){
    val accounts=b.accounts.filter{!it.archived}
    val categories=b.categories.filter{it.type==Type.EXPENSE && !it.archived}
    if(accounts.isEmpty() || categories.isEmpty()){Small("Add an account and expense category first.");return}
    var account by remember{mutableStateOf(accounts.first().id)}
    var category by remember{mutableStateOf(categories.first().id)}
    var day by remember{mutableLongStateOf(today)}
    var title by remember{mutableStateOf("")}
    var group by remember{mutableStateOf("")}
    var total by remember{mutableStateOf("")}
    var division by remember{mutableStateOf(Division.EQUAL)}
    var people by remember{mutableStateOf(listOf(Participant(SELF),Participant("")))}
    val groups=b.bills.asReversed().map{it.group}.filter{it.isNotBlank()}.distinct()
    Field("Bill name",title){title=it}
    Field("Group (optional)",group){group=it}
    Pills(groups,groups.indexOf(group)){i->
        group=groups[i]
        people=b.bills.last{it.group==group}.parts.map{Participant(it.name)}
    }
    Field("Total in taka",total){total=it}
    DateButton(day){day=it}
    Pills(accounts.map{it.name},accounts.indexOfFirst{it.id==account}){account=accounts[it].id}
    Pills(categories.map{b.label(it.id)},categories.indexOfFirst{it.id==category}){category=categories[it].id}
    Pills(Division.entries.map{it.pretty()},division.ordinal){division=Division.entries[it]}
    Small("Enter what each person paid. Use a zero share to exclude someone. Spare poisha go to the largest remainders in list order.")
    people.forEachIndexed{i,p->
        fun update(row:Participant){people=people.toMutableList().apply{set(i,row)}}
        HorizontalDivider()
        if(i==0)Text(SELF) else Field("Person",p.name){update(p.copy(name=it))}
        Field("Paid",p.paid){update(p.copy(paid=it))}
        if(division==Division.EQUAL)Check("Include in split",p.weight!="0"){update(p.copy(weight=if(it)"1" else "0"))}
        else Field(division.pretty(),p.weight){update(p.copy(weight=it))}
        if(i>0)TextButton({people=people.filterIndexed{j,_->j!=i}}){Text("Remove person")}
    }
    TextButton({people=people+Participant("")},enabled=people.size<50){Text("Add person")}
    val parts=runCatching{people.map{p->PersonShare(p.name.trim(),calculate(p.paid),when(division){
        Division.EQUAL->if(p.weight=="0")0 else 1
        Division.SHARES->p.weight.toLong()
        else->calculate(p.weight)
    })}}.getOrNull()
    val preview=runCatching{distribute(calculate(total),requireNotNull(parts),division)}.getOrNull()
    if(preview!=null && parts!=null){
        Heading("Settlement preview")
        parts.forEachIndexed{i,p->PairRow(p.name,money(preview.shares[i]))}
        preview.debts.forEach{PairRow(it.from+" → "+it.to,money(it.amount))}
        Button({vm.change({
            require(it.sequence==b.sequence)
            it.shareBill(title,group,calculate(total),parts,division,account,category,day)
        },done)},enabled=title.isNotBlank() && !vm.busy){Text("Confirm split")}
    }else Small("Check names, total paid and participant shares.")
}
