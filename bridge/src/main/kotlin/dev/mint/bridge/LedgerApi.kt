package dev.mint.bridge

import dev.mint.ledger.*
import java.time.LocalDate
import java.time.LocalTime
import java.security.MessageDigest
import java.util.Base64
import kotlinx.serialization.*
import kotlinx.serialization.json.Json

@Serializable data class AttachmentInfo(
    val id:String,val name:String,val size:Long,val mediaType:String
)
@Serializable data class AttachmentDiscardRequest(val id:String,val draftKey:String)
@Serializable data class AttachmentDownloadRequest(val id:String,val entryId:String?=null,val draftKey:String?=null)
@Serializable data class Line(
    val id:String="", val version:Int=-1, val type:Type, val day:String,val time:String,
    val account:String,val amount:String,val category:String?=null,val destination:String?=null,
    val fee:String="",val deducted:Boolean=false,val note:String="",val merchant:String="",
    val reference:String="",val tags:String="",val star:Boolean=false,
    val allocation:Map<String,String>?=null,val purchase:String?=null,
    val attachmentIds:List<String>?=null,val draftKey:String=""
)
@Serializable data class CardSettings(
    val limit:String,val pool:String,val closingDay:Int,val cutoff:Int,val dueDay:Int,
    val minimum:String,val target:String,val window:SpendWindow
)
@Serializable data class Mutation(
    val operation:String,val sequence:Long,val action:String="save",val rows:List<Line> = emptyList(),
    val migration:ImportRequest?=null,
    val foreign:Foreign?=null,val quote:Quote?=null,val precision:Int=2,
    val day:String="",val memo:String="",val account:String="",val actual:String="",val confirmed:Boolean=false,
    val fee:String="",val subject:String="",val linked:String="",val cadence:Cadence=Cadence.MONTHLY,val every:Int=1,
    val mode:Posting=Posting.REVIEW,val subscription:Boolean=false,val count:Int=0,val monthEnd:Boolean=false,
    val settings:CardSettings?=null,val minimum:String="",
    val trial:Boolean=false,val noticeDays:Int=3,val note:String="",
    val lent:Boolean=true,val writeOff:Boolean=false,val division:Division=Division.EQUAL,
    val participants:List<ParticipantInput> = emptyList(),
    val budget:BudgetInput?=null,val bank:BankInput?=null,val weekdays:Set<Int> = emptySet(),val end:String="",
    val bulk:BulkPatch?=null
)
@Serializable private data class AccountInfo(val id:String,val name:String,val group:String,val kind:String,val archived:Boolean,val balance:String)
@Serializable private data class CategoryInfo(val id:String,val label:String,val type:Type,val archived:Boolean)
@Serializable private data class Record(val input:Line,val title:String,val income:String,val expense:String,
    val legs:Map<String,String>,val files:List<String>,val split:Boolean,
    val attachments:List<AttachmentInfo> = emptyList())
@Serializable private data class Series(
    val id:String,val name:String,val cadence:Cadence,val every:Int,val mode:Posting,val paused:Boolean,
    val ended:Boolean,val next:String?,val amount:String,val annual:String?,
    val monthly:String?,val notice:String?,val trial:String?,val account:String,val category:String?,
    val original:String,val prices:Map<String,String>,val editablePrice:Boolean,val note:String
)
@Serializable private data class Review(
    val key:String,val name:String,val day:String,val amount:String,val reason:String,val reminder:Boolean,val matches:List<String>
)
@Serializable private data class Finance(
    val purchase:String,val source:String,val financed:String,val paid:String,val refunded:String,
    val remaining:String,val upcoming:Map<String,String>,val payments:List<String>
)
@Serializable private data class Billing(
    val day:String,val cutoff:String,val due:String,val amount:String,val minimum:String,
    val paid:String,val refunded:String,val remaining:String,val minimumLeft:String,
    val saved:Boolean,val changed:Boolean,val overdue:Boolean
)
@Serializable private data class CardInfo(
    val account:String,val settings:CardSettings,val outstanding:String,val credit:String,val used:String,
    val available:String,val utilization:String,val spend:String,val payments:List<String>,val reviews:List<Billing>
)
private fun CardView.info()=CardInfo(terms.account,CardSettings(decimal(terms.limit),terms.pool,terms.closingDay,
    terms.cutoff,terms.dueDay,decimal(terms.minimum),decimal(terms.target),terms.window),
    decimal(outstanding),decimal(credit),decimal(used),decimal(available),utilization,decimal(spend),
    cashFlow.map{it.id},reviews.map{r->
        val s=r.statement
        Billing(s.close.toLocalDate().toString(),s.close.toLocalTime().toString(),LocalDate.ofEpochDay(s.due).toString(),
            decimal(s.amount),decimal(s.minimum),decimal(r.paid),decimal(r.refunded),decimal(r.remaining),
            decimal(r.minimumLeft),r.saved,r.changed,r.overdue)
    })
@Serializable private data class Snapshot(
    val fx:Currencies,val nativeBalances:Map<String,String>,val valuations:Map<String,String?>,
    val proposals:List<Proposal>,val loans:List<LoanInfo>,val bills:List<BillInfo>,
    val goals:List<GoalInfo>,val bank:List<PlanInfo>,val cards:List<CardInfo>,
    val plans:List<Finance>,val eligible:List<String>,
    val sequence:Long,val today:String,val accounts:List<AccountInfo>,val categories:List<CategoryInfo>,
    val records:List<Record>,val net:String,val memos:Map<String,String>,val rules:List<Series>,val dues:List<Review>
)
class Conflict:Exception()
class LedgerApi(
    private val repo:Repository,
    private val receipts:Receipts?=null,
    private val canWrite:()->Boolean={true}
){
    private val json=Json{encodeDefaults=true}
    private data class StagedAttachment(
        val attachment:Attachment,
        val sessionId:String,
        val draftKey:String,
        val expiresAtMs:Long
    )
    private val stagedAttachments=mutableMapOf<String,StagedAttachment>()
    @Volatile private var startupSwept=false
    private val allowedAttachmentTypes=setOf("image/jpeg","image/png","image/webp","application/pdf","text/plain")
    private val maxAttachmentsPerEntry=5
    private val stagedTtlMs=15*60*1000L
    private fun monotonicMs()=System.nanoTime()/1_000_000L
    private fun sanitizeFileName(raw:String):String{
        val cleaned=raw.replace('\\','/').substringAfterLast('/')
            .filter{it.code>=0x20 && it.code!=0x7f && it!='"' && it!='\''}
            .replace(Regex("\\s+")," ").trim().take(160)
        return cleaned.ifBlank{"attachment"}
    }
    private fun validAttachmentContent(mime:String,bytes:ByteArray):Boolean{
        if(bytes.isEmpty() || mime !in allowedAttachmentTypes)return false
        return when(mime){
            "image/png"->bytes.size>=8 &&
                bytes[0]==0x89.toByte() && bytes[1]==0x50.toByte() && bytes[2]==0x4E.toByte() && bytes[3]==0x47.toByte() &&
                bytes[4]==0x0D.toByte() && bytes[5]==0x0A.toByte() && bytes[6]==0x1A.toByte() && bytes[7]==0x0A.toByte()
            "image/jpeg"->bytes.size>=3 &&
                bytes[0]==0xFF.toByte() && bytes[1]==0xD8.toByte() && bytes[2]==0xFF.toByte()
            "image/webp"->bytes.size>=12 &&
                bytes.copyOfRange(0,4).decodeToString()=="RIFF" &&
                bytes.copyOfRange(8,12).decodeToString()=="WEBP"
            "application/pdf"->bytes.size>=5 && bytes.copyOfRange(0,5).decodeToString()=="%PDF-"
            "text/plain"->!bytes.contains(0) && runCatching{bytes.decodeToString(throwOnInvalidSequence=true)}.isSuccess
            else->false
        }
    }
    @Synchronized private fun ensureStartupSweepLocked(book:Book){
        if(startupSwept)return
        receipts?.sweepStagedOrphans(book,stagedAttachments.keys)
        startupSwept=true
    }
    /** Safe recovery sweep for crash-orphaned staged files; tolerates locked/unavailable storage. */
    @Synchronized fun recoverStagedAttachments():Int{
        val store=receipts?:return 0
        val book=runCatching{repo.read()}.getOrNull()?:return 0
        val removed=store.sweepStagedOrphans(book,stagedAttachments.keys)
        startupSwept=true
        return removed
    }
    @Synchronized private fun purgeExpiredStagedLocked(book:Book){
        ensureStartupSweepLocked(book)
        val nowMs=monotonicMs()
        val expired=stagedAttachments.values.filter{it.expiresAtMs<=nowMs}.map{it.attachment.id}
        expired.forEach{id->
            stagedAttachments.remove(id)
            receipts?.removeUnreferenced(id,book)
        }
    }
    @Synchronized fun stageAttachment(
        sessionId:String,
        draftKey:String,
        fileName:String,
        mediaType:String,
        bytes:ByteArray
    ):AttachmentInfo{
        check(canWrite())
        val store=receipts?:throw IllegalStateException("Attachments unavailable")
        require(sessionId.isNotBlank()){"Session required"}
        require(draftKey.matches(Regex("[A-Za-z0-9_-]{8,64}"))){"Invalid draft binding"}
        require(bytes.size in 1..Receipts.maxFile){"Attachment must be 1 byte to 4 MiB"}
        val cleanMime=mediaType.substringBefore(';').trim().lowercase()
        require(validAttachmentContent(cleanMime,bytes)){"Unsupported or mismatched attachment file type"}
        val book=repo.read()
        purgeExpiredStagedLocked(book)
        val draftCount=stagedAttachments.values.count{it.sessionId==sessionId && it.draftKey==draftKey}
        require(draftCount<maxAttachmentsPerEntry){"At most $maxAttachmentsPerEntry attachments per entry"}
        val committedBytes=book.files().sumOf{it.size}
        val stagedBytes=stagedAttachments.values.sumOf{it.attachment.size}
        require(committedBytes+stagedBytes+bytes.size<=Receipts.maxTotal){"Attachments exceed 12 MiB total limit"}
        val cleanName=sanitizeFileName(fileName)
        val attachment=try{store.addStaged(cleanName,cleanMime,bytes)}finally{bytes.fill(0)}
        stagedAttachments[attachment.id]=StagedAttachment(attachment,sessionId,draftKey,monotonicMs()+stagedTtlMs)
        return AttachmentInfo(attachment.id,attachment.name,attachment.size,attachment.mediaType)
    }
    @Synchronized fun discardAttachment(sessionId:String,draftKey:String,attachmentId:String):Boolean{
        val book=repo.read()
        purgeExpiredStagedLocked(book)
        val staged=stagedAttachments[attachmentId]?:return false
        if(staged.sessionId!=sessionId || staged.draftKey!=draftKey)return false
        stagedAttachments.remove(attachmentId)
        receipts?.removeUnreferenced(attachmentId,book)
        return true
    }
    @Synchronized fun cleanupSessionAttachments(sessionId:String){
        val ids=stagedAttachments.values.filter{it.sessionId==sessionId}.map{it.attachment.id}
        ids.forEach{stagedAttachments.remove(it)}
        val book=runCatching{repo.read()}.getOrNull()?:return
        purgeExpiredStagedLocked(book)
        ids.forEach{id->receipts?.removeUnreferenced(id,book)}
    }
    @Synchronized fun downloadAttachment(
        sessionId:String,
        attachmentId:String,
        entryId:String?=null,
        draftKey:String?=null
    ):Pair<AttachmentInfo,ByteArray>{
        check(canWrite())
        val store=receipts?:throw IllegalStateException("Attachments unavailable")
        val book=repo.read()
        purgeExpiredStagedLocked(book)
        val staged=stagedAttachments[attachmentId]
        val attachment=when{
            staged!=null && staged.sessionId==sessionId && !draftKey.isNullOrBlank() && staged.draftKey==draftKey->staged.attachment
            !entryId.isNullOrBlank()->book.posted.firstOrNull{it.id==entryId}?.attachments?.firstOrNull{it.id==attachmentId}
                ?:throw IllegalArgumentException("Attachment not found on entry")
            else->throw IllegalArgumentException("Attachment not authorized for this draft or entry")
        }
        val bytes=store.read(attachment)
        return AttachmentInfo(attachment.id,attachment.name,attachment.size,attachment.mediaType) to bytes
    }
    fun encodeAttachmentInfo(info:AttachmentInfo)=json.encodeToString(info)
    fun decodeDiscardRequest(body:String)=json.decodeFromString<AttachmentDiscardRequest>(body)
    fun decodeDownloadRequest(body:String)=json.decodeFromString<AttachmentDownloadRequest>(body)
    fun previewImport(body:String)=json.encodeToString(repo.read().stageImport(json.decodeFromString<ImportRequest>(body)).review)
    fun previewBulkEdit(body:String):String{
        val cmd=json.decodeFromString<Mutation>(body)
        val book=repo.read()
        if(cmd.sequence!=book.sequence)throw Conflict()
        return json.encodeToString(book.previewBulkPatch(requireNotNull(cmd.bulk)))
    }
    fun report(body:String)=repo.read().reportResponse(json.decodeFromString<ReportRequest>(body))
    fun snapshot():String{
        val b=repo.read()
        ensureStartupSweepLocked(b)
        val balances=b.balances()
        val accounts=b.accounts.map{AccountInfo(it.id,it.name,it.group,it.kind.name,it.archived,decimal(balances.getValue(it.id)))}
        val cats=b.categories.map{CategoryInfo(it.id,b.label(it.id),it.type,it.archived)}
        val entries=b.posted.sortedWith(compareByDescending<Entry>{it.day}.thenByDescending{it.minute}.thenByDescending{it.recorded}).map{e->
            val row=Line(e.id,e.version,e.type,e.date.toString(),LocalTime.ofSecondOfDay(e.minute*60L).toString(),
                e.account,decimal(e.amount),e.category,e.destination,if(e.fee==0L)"" else decimal(e.fee),
                e.deducted,e.note,e.merchant,e.reference,e.tags.joinToString(", "),e.star,e.split.mapValues{decimal(it.value)},e.purchase)
            Record(row,b.title(e),decimal(e.income),decimal(e.expense),e.legs().mapValues{decimal(it.value)},
                e.attachments.map{it.name},e.split.isNotEmpty(),
                e.attachments.map{AttachmentInfo(it.id,it.name,it.size,it.mediaType)})
        }
        val rules=b.rules.map{r->Series(r.id,r.name,r.cadence,r.every,r.mode,r.paused,r.cancelled,r.next()?.toString(),
            decimal(r.nextAmount()),if(r.subscription)decimal(r.annual()) else null,
            if(r.subscription)decimal(r.monthly()) else null,r.renewalNotice(now().toLocalDate()),
            r.trialEnd?.let{LocalDate.ofEpochDay(it).toString()},b.account(r.template.account).name,
            r.template.category?.let{b.label(it)},decimal(r.template.amount),
            r.prices.associate{LocalDate.ofEpochDay(it.day).toString() to decimal(it.amount)},
            r.template.split.isEmpty(),r.template.note)}
        val dues=b.dues.filter{it.waiting}.map{d->
            val r=b.rules.single{it.id==d.rule}
            Review(d.key,r.name,LocalDate.ofEpochDay(d.day).toString(),decimal(r.price(d.day)),d.reason,
                d.outcome==Outcome.REMINDER,b.matches(r,d.day).map{it.id})
        }
        val plans=b.installments.map{plan->
            val p=b.progress(plan)
            Finance(plan.purchase,plan.source,decimal(p.financed),decimal(p.paid),decimal(p.refunded),
                decimal(p.remaining),p.upcoming.associate{it.date.toString() to decimal(it.amount)},plan.payments)
        }
        val excluded=b.posted.mapNotNull{it.purchase}.toSet()+plans.map{it.purchase}
        val eligible=b.posted.filter{e->e.type==Type.EXPENSE && e.id !in excluded &&
            b.account(e.account).let{it.kind.liability && !it.archived} && e.date<=now().toLocalDate()}.map{it.id}
        return json.encodeToString(Snapshot(b.fx,b.fx.units.keys.associateWith{b.nativeBalance(it).toPlainString()},b.fx.units.keys.associateWith{b.valuation(it)?.let(::decimal)},b.proposals(),b.loanInfo(),b.billInfo(),b.goalInfo(),b.bankInfo(),b.cards.map{b.cardView(it.account).info()},plans,eligible,b.sequence,now().toLocalDate().toString(),accounts,cats,entries,
            decimal(b.worth()),b.memos.mapKeys{LocalDate.ofEpochDay(it.key).toString()},rules,dues))
    }
    fun splitPreview(body:String):String{
        val cmd=json.decodeFromString<Mutation>(body)
        if(cmd.sequence!=repo.read().sequence)throw Conflict()
        val split=distribute(amount(cmd.actual),cmd.people(),cmd.division)
        return json.encodeToString(SplitPreview(split.shares.map{decimal(it)},
            split.debts.map{it.from+" → "+it.to+" · "+money(it.amount)}))
    }
    fun budgetPreview(body:String):String{
        val cmd=json.decodeFromString<Mutation>(body)
        val book=repo.read()
        if(cmd.sequence!=book.sequence)throw Conflict()
        return book.budgetInfo(cmd)
    }
    fun receipt(id:String)=if(id in repo.read().desktopReceipts)"committed" else "unknown"
    private fun amount(value:String):Long{
        require(value.matches(Regex("[0-9]{1,13}(\\.[0-9]{1,2})?"))){"Use a decimal amount in taka"}
        return calculate(value)
    }
    private fun date(value:String)=LocalDate.parse(value).also{
        require(!it.isAfter(now().toLocalDate())){"Use the phone for planned entries"}
    }.toEpochDay()
    private fun apply(
        b:Book,
        line:Line,
        sessionId:String,
        consumedStagedIds:MutableSet<String>,
        touchedDraftKeys:MutableSet<String>
    ):Book{
        val old=if(line.id.isEmpty())null else b.current.firstOrNull{it.id==line.id} ?: throw Conflict()
        if((old?.version ?: -1)!=line.version || (old!=null && old.status!=Status.POSTED))throw Conflict()
        require(line.type in listOf(Type.EXPENSE,Type.INCOME,Type.TRANSFER,Type.REFUND)){"Edit this kind on the phone"}
        require(old==null || old.type==line.type){"Keep the original entry type"}
        require(line.note.length<=2048 && line.tags.length<=512 && line.reference.length<=256 && line.merchant.length<=256)
        val day=date(line.day)
        val time=LocalTime.parse(line.time)
        require(time.second==0 && time.nano==0)
        val value=amount(line.amount)
        val base=old?.next() ?: Entry(line.account,line.type,value,day,0)
        val allocation=line.allocation?.mapValues{amount(it.value)}?:base.split
        require(allocation.isEmpty() || allocation.size>=2 && base.exchange==null)
        require(old==null || line.purchase==old.purchase)
        if(line.type==Type.REFUND){
            val purchase=b.posted.single{it.id==line.purchase}
            require(purchase.type==Type.EXPENSE && purchase.exchange==null && purchase.account==line.account &&
                purchase.category==line.category && b.bills.none{it.purchase==purchase.id})
        }
        val resolvedAttachments=if(line.attachmentIds==null){
            base.attachments
        }else{
            val ids=line.attachmentIds
            require(ids.size<=maxAttachmentsPerEntry && ids.distinct().size==ids.size){"Check attachments"}
            val existingById=old?.attachments.orEmpty().associateBy{it.id}
            if(line.draftKey.isNotBlank())touchedDraftKeys.add(line.draftKey)
            ids.map{attId->
                existingById[attId]?:run{
                    require(line.draftKey.isNotBlank() && sessionId.isNotBlank()){"Upload expired. Re-upload attachment."}
                    val staged=stagedAttachments[attId]
                    require(staged!=null && staged.sessionId==sessionId && staged.draftKey==line.draftKey && staged.expiresAtMs>monotonicMs()){
                        "Attachment expired or does not belong to this draft"
                    }
                    consumedStagedIds.add(attId)
                    staged.attachment
                }
            }
        }
        val e=base.copy(split=allocation,purchase=line.purchase,account=line.account,amount=value,day=day,minute=time.toSecondOfDay()/60,
            category=line.category,destination=line.destination,fee=if(line.fee.isBlank())0 else amount(line.fee),
            deducted=line.deducted,note=line.note,merchant=line.merchant,reference=line.reference,star=line.star,
            tags=line.tags.split(',').toSet(),attachments=resolvedAttachments)
        return b.post(e)
    }
    @Synchronized fun submit(body:String,sessionId:String=""):String{
        val cmd=json.decodeFromString<Mutation>(body)
        require(cmd.operation.matches(Regex("[a-z0-9-]{16,64}")))
        val b=repo.read()
        purgeExpiredStagedLocked(b)
        val fingerprint=Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(body.toByteArray()))
        b.desktopReceipts[cmd.operation]?.let{if(it!=fingerprint)throw Conflict();return "replayed"}
        if(b.sequence!=cmd.sequence)throw Conflict()
        val consumedStagedIds=mutableSetOf<String>()
        val touchedDraftKeys=mutableSetOf<String>()
        val next=when(cmd.action){
            "import"->b.stageImport(requireNotNull(cmd.migration)).confirm(cmd.sequence)
            "rate"->b.copy(fx=b.fx.add(requireNotNull(cmd.quote),cmd.precision))
            "reportCurrency"->b.copy(fx=b.fx.copy(reporting=cmd.memo)).verified()
            "denominate"->b.denominate(cmd.account,cmd.memo)
            "foreign"->b.post(b.foreign(requireNotNull(cmd.foreign)))
            "smsIgnore"->b.ignoreSignal(cmd.subject)
            "smsLink"->b.linkSignal(cmd.subject,cmd.linked)
            "smsPair"->b.pairSignals(cmd.subject,cmd.linked)
            "smsUndo"->b.undoSignal(cmd.subject)
            "smsConfirm"->{
                val line=cmd.rows.single()
                require(line.id.isBlank() && line.version == -1 && line.type!=Type.ADJUSTMENT)
                require(line.note.length<=2048 && line.tags.length<=512 && line.reference.length<=256 && line.merchant.length<=256)
                val time=LocalTime.parse(line.time)
                require(time.second==0 && time.nano==0)
                val fee=amount(line.fee.ifBlank{"0"})
                val transfer=line.type==Type.TRANSFER
                val e=Entry(line.account,line.type,amount(line.amount),date(line.day),time.toSecondOfDay()/60,
                    category=line.category,destination=line.destination,fee=if(transfer)fee else 0L,
                    deducted=line.deducted,purchase=cmd.linked.ifBlank{null},note=line.note,merchant=line.merchant,
                    reference=line.reference,star=line.star,tags=line.tags.split(',').filter{it.isNotBlank()}.toSet())
                b.acceptSignal(cmd.subject,e,charge=if(transfer)0 else fee,separate=cmd.confirmed)
            }
            "loan"->{
                require(cmd.confirmed)
                b.lend(cmd.memo,cmd.lent,amount(cmd.actual),cmd.account,date(cmd.day),
                    cmd.end.takeIf{it.isNotBlank()}?.let{LocalDate.parse(it).toEpochDay()},cmd.note)
            }
            "settle"->{
                require(cmd.confirmed)
                val loan=b.loans.single{it.id==cmd.subject}
                b.settle(loan,amount(cmd.actual),cmd.account,date(cmd.day),amount(cmd.fee.ifBlank{"0"}),
                    cmd.linked.takeIf{it.isNotBlank()},cmd.writeOff)
            }
            "bill"->{
                require(cmd.confirmed)
                b.shareBill(cmd.memo,cmd.note,amount(cmd.actual),cmd.people(),cmd.division,cmd.account,cmd.linked,date(cmd.day))
            }
            "peer","billRefund"->{
                require(cmd.confirmed)
                val bill=b.bills.single{it.id==cmd.subject}
                if(cmd.action=="peer")b.recordPeer(bill,bill.debts.single{it.id==cmd.linked},amount(cmd.actual),date(cmd.day))
                else b.refundBill(bill,amount(cmd.actual),date(cmd.day))
            }
            "goal"->{
                val old=cmd.subject.takeIf{it.isNotEmpty()}?.let{k->b.goals.single{it.id==k}}
                val monthly=amount(cmd.minimum)
                require(monthly==0L || cmd.confirmed)
                val next=if(monthly>0)LocalDate.parse(cmd.day).toEpochDay() else null
                val deadline=cmd.end.takeIf{it.isNotBlank()}?.let{LocalDate.parse(it).toEpochDay()}
                b.saveGoal(Goal(cmd.memo.trim(),amount(cmd.actual),cmd.account,deadline,
                    paused=old?.paused?:false,monthly=monthly,next=next,funding=cmd.linked.takeIf{monthly>0 && it.isNotBlank()},id=old?.id?:id())).catchUp()
            }
            "goalMove"->{
                require(cmd.confirmed)
                val n=amount(cmd.actual)
                b.goalMove(cmd.subject,if(cmd.memo=="release")-n else n,date(cmd.day),cmd.linked.takeIf{it.isNotBlank()})
            }
            "goalState"->{require(cmd.confirmed);b.goalState(cmd.subject,cmd.memo)}
            "limit","override","removeLimit"->{require(cmd.confirmed);b.budgetChange(cmd)}
            "bulkPatch"->{
                val patch=requireNotNull(cmd.bulk)
                b.applyBulkPatch(patch)
            }
            "save"->{
                require(cmd.rows.size in 1..200)
                cmd.rows.foldIndexed(b){idx,book,row->
                    try{apply(book,row,sessionId,consumedStagedIds,touchedDraftKeys)}
                    catch(e:Conflict){throw e}
                    catch(e:IllegalArgumentException){
                        val detail=e.message?.takeIf{it.contains("Attachment",true) || it.contains("Upload",true)}
                        throw IllegalArgumentException(detail ?: ("Row "+(idx+1)+" · Check amount, available funds, date and category. No rows saved."))
                    }
                    catch(_:Exception){throw IllegalArgumentException("Row "+(idx+1)+" · Check amount, available funds, date and category. No rows saved.")}
                }
            }
            "card"->{
                val t=requireNotNull(cmd.settings)
                b.configureCard(CardTerms(cmd.account,amount(t.limit),t.closingDay,t.cutoff,t.dueDay,
                    amount(t.minimum),t.pool.trim(),amount(t.target),t.window))
            }
            "statement"->{
                require(cmd.confirmed)
                b.recordStatement(cmd.account,date(cmd.day),amount(cmd.actual),amount(cmd.minimum))
            }
            "finance"->{
                require(cmd.confirmed)
                b.finance(cmd.subject,cmd.account,LocalDate.parse(cmd.day).toEpochDay(),cmd.count,amount(cmd.actual))
            }
            "installmentRefund"->{
                require(cmd.confirmed && b.installments.any{it.purchase==cmd.subject})
                val sale=b.posted.single{it.id==cmd.subject}
                b.post(Entry(sale.account,Type.REFUND,amount(cmd.actual),date(cmd.day),now().toLocalTime().toSecondOfDay()/60,
                    sale.category,purchase=sale.id,note="Refund · "+b.title(sale)))
            }
            "principal"->{
                require(cmd.confirmed)
                val plan=b.installments.single{it.purchase==cmd.subject}
                b.payPrincipal(plan,amount(cmd.actual),date(cmd.day),amount(cmd.fee))
            }
            "subscribe"->{
                require(cmd.mode!=Posting.AUTOMATIC || cmd.confirmed)
                b.subscribe(cmd.memo,cmd.account,cmd.linked,amount(cmd.actual),LocalDate.parse(cmd.day),
                    cmd.cadence,cmd.mode,cmd.trial,cmd.noticeDays,cmd.note).catchUp()
            }
            "price"->b.reprice(cmd.subject,amount(cmd.actual),LocalDate.parse(cmd.day))
            "schedule"->{
                require(cmd.mode!=Posting.AUTOMATIC || cmd.confirmed)
                b.schedule(cmd.subject,cmd.memo,LocalDate.parse(cmd.day),cmd.cadence,cmd.every,cmd.mode,cmd.count,
                    cmd.subscription,cmd.monthEnd,cmd.end.takeIf{it.isNotEmpty()}?.let{LocalDate.parse(it)},cmd.weekdays).catchUp()
            }
            "pause","resume","cancel"->b.ruleState(cmd.subject,cmd.action)
            "skip","link","post"->b.decideDue(cmd.subject,cmd.action,cmd.linked,cmd.actual.takeIf{it.isNotBlank()}?.let{amount(it)})
            "bankCreate"->{
                val input=requireNotNull(cmd.bank)
                require(!input.auto || cmd.confirmed)
                val day=LocalDate.parse(cmd.day).toEpochDay()
                val fixed=input.kind==BankKind.FIXED_FEE
                b.addBank(BankPlan(cmd.memo.trim(),cmd.account,cmd.linked,input.kind,day,cmd.every,input.basis,
                    input.compound,if(fixed)emptyMap() else mapOf(day to cmd.actual),
                    if(fixed)amount(cmd.actual) else 0,input.tax,input.auto)).catchUp()
            }
            "bankRate"->b.amendBank(cmd.subject,LocalDate.parse(cmd.day).toEpochDay(),cmd.actual).catchUp()
            "bankClose"->{require(cmd.confirmed);b.amendBank(cmd.subject,LocalDate.parse(cmd.day).toEpochDay()).catchUp()}
            "bankResolve"->{
                require(cmd.confirmed)
                b.resolveBank(cmd.subject,cmd.actual.takeIf{it.isNotBlank()}?.let{amount(it)},
                    cmd.linked.takeIf{it.isNotBlank()},cmd.memo=="skip")
            }
            "revise"->{
                require(cmd.confirmed)
                b.reviseNext(cmd.subject,LocalDate.parse(cmd.day).toEpochDay(),amount(cmd.actual),cmd.memo=="future")
            }
            "scan"->b.catchUp()
            "memo"->{
                val day=date(cmd.day)
                require(cmd.memo.length<=2048)
                b.copy(memos=if(cmd.memo.isBlank())b.memos-day else b.memos+(day to cmd.memo.trim()))
            }
            "reconcile"->{
                val target=amount(cmd.actual)
                val account=b.account(cmd.account)
                require(!account.archived)
                b.reconcile(cmd.account,now().toLocalDate().toEpochDay(),if(account.kind.liability)-target else target,cmd.memo,cmd.confirmed)
            }
            else->error("Unknown action")
        }
        check(canWrite())
        val committed=try{repo.commit(b.sequence,next.copy(desktopReceipts=b.desktopReceipts+(cmd.operation to fingerprint)))}
        catch(e:IllegalStateException){throw Conflict()}
        consumedStagedIds.forEach{
            stagedAttachments.remove(it)
            receipts?.clearStagedMarker(it)
        }
        if(sessionId.isNotBlank() && touchedDraftKeys.isNotEmpty()){
            val unusedForDraft=stagedAttachments.values
                .filter{it.sessionId==sessionId && it.draftKey in touchedDraftKeys}
                .map{it.attachment.id}
            unusedForDraft.forEach{id->
                stagedAttachments.remove(id)
                receipts?.removeUnreferenced(id,committed)
            }
        }
        return "committed"
    }
}
