package dev.mint.bridge
import dev.mint.ledger.*
import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import java.util.Base64
@Serializable data class ReportRequest(val sequence:Long,val scope:ScopeReport,val format:String="",val password:String="")
internal fun Book.reportResponse(request:ReportRequest):String{
    if(sequence!=request.sequence)throw Conflict()
    val report=analyze(request.scope)
    return if(request.format.isEmpty())Json{encodeDefaults=true}.encodeToString(report)
        else Base64.getEncoder().encodeToString(report.output(request.format,request.password))
}
