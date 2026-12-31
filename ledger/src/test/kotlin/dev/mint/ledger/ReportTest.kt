package dev.mint.ledger
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipInputStream
class ReportTest{
    @Test fun export(){
        val fixture=AnalysisTest()
        val r=fixture.b.analyze(fixture.q.copy(category="Food"))
        val data=r.output("csv").decodeToString()
        assertTrue(data.contains("'=1+1, বাংলা"))
        assertTrue(data.contains("৳5,375"))
        assertFalse(data.contains("৳16,125"))
        val x=r.output("xlsx")
        ZipInputStream(x.inputStream()).use{zip->
            var sheet=""
            while(true){
                val next=zip.nextEntry?:break
                if(next.name.endsWith("sheet1.xml"))sheet=zip.readBytes().decodeToString()
            }
            assertFalse(sheet.contains("<f>"))
            assertTrue(sheet.contains("=1+1, বাংলা"))
        }
        val html=r.printable()
        assertTrue(html.contains("৳5,375"))
        val locked=r.output("csv","fixture-only")
        assertFalse(locked.decodeToString().contains("বাংলা"))
        assertThrows(IllegalArgumentException::class.java){r.output("xlsx","abc")}
        val dir=File("build/report-fixtures").apply{mkdirs()}
        File(dir,"sample.xlsx").writeBytes(x)
        File(dir,"sample.csv").writeText(data)
        File(dir,"sample.html").writeText(html)
        File(dir,"locked.html").writeBytes(locked)
        val big=r.copy(rows=List(2500){r.rows.single().copy(note="<script>bad()</script> · বাংলা · "+it)})
        assertFalse(big.printable().contains("<script>"))
        File(dir,"large.xlsx").writeBytes(big.output("xlsx"))
        File(dir,"large.html").writeText(big.printable())
    }
}
