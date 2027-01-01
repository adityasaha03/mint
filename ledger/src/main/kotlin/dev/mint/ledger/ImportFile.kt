package dev.mint.ledger

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/** Read values only. Never evaluate spreadsheet formulas or follow relationships. */
internal object ImportFile {
    fun rows(bytes:ByteArray):List<List<String>>{
        require(bytes.size in 1..1048576){"Choose a file up to 1 MiB"}
        if(bytes[0]==80.toByte() && bytes.getOrNull(1)==75.toByte())return workbook(bytes)
        val text=bytes.decodeToString(throwOnInvalidSequence=true).removePrefix("\uFEFF")
        val first=text.lineSequence().first()
        val sep=listOf('\t',';',',').maxBy{ch->first.count{it==ch}}
        val rows=mutableListOf<List<String>>()
        var row=mutableListOf<String>()
        val value=StringBuilder()
        var quoted=false
        var end=false
        var i=0
        while(i<=text.length){
            val ch=text.getOrNull(i++)?:'\n'
            when{
                quoted && ch=='"' && text.getOrNull(i)=='"'->{value.append('"');i++}
                quoted && ch=='"'->{quoted=false;end=true}
                quoted->value.append(ch)
                ch==sep || ch=='\n' || ch=='\r'->{
                    row+=value.toString().trim()
                    value.clear()
                    end=false
                    require(row.size<=64)
                    if(ch!=sep){
                        if(row.any{it.isNotBlank()})rows+=row
                        row=mutableListOf()
                        require(rows.size<=1001){"Limit each import to 1,000 rows"}
                    }
                }
                ch=='"' && value.isEmpty() && !end->quoted=true
                else->{require(ch!='"' && !end){"Invalid quoting"};value.append(ch)}
            }
        }
        require(!quoted){"Unclosed quote"}
        return rows
    }

    private fun workbook(bytes:ByteArray):List<List<String>>{
        val xml=mutableMapOf<String,ByteArray>()
        var left=4*1024*1024
        ZipInputStream(bytes.inputStream()).use{zip->
            repeat(128){
                val item=zip.nextEntry?:return@use
                val out=java.io.ByteArrayOutputStream()
                val buf=ByteArray(8192)
                while(true){
                    val n=zip.read(buf)
                    if(n<0)break
                    left-=n
                    require(left>=0){"Workbook too large"}
                    out.write(buf,0,n)
                }
                if(item.name.startsWith("xl/worksheets/") && item.name.endsWith(".xml"))
                    require(item.name=="xl/worksheets/sheet1.xml"){"Export one worksheet at a time"}
                require(xml.put(item.name,out.toByteArray())==null)
            }
            error("Too many workbook parts")
        }
        fun parse(name:String,handler:DefaultHandler){
            val raw=xml.getValue(name)
            val text=raw.decodeToString(throwOnInvalidSequence=true)
            require('<' in text && "<!" !in text && '\u0000' !in text){"Unsupported worksheet markup"}
            val parser=SAXParserFactory.newInstance().apply{isNamespaceAware=true}.newSAXParser()
            parser.parse(org.xml.sax.InputSource(text.reader()),handler)
        }
        val strings=mutableListOf<String>()
        val result=mutableListOf<List<String>>()
        val reader=object:DefaultHandler(){
            var row=mutableListOf<String>()
            var type=""
            val value=StringBuilder()
            var collecting=false
            override fun startElement(uri:String,key:String,q:String,a:Attributes){
                when(key){
                    "f"->error("Export values without formulas")
                    "row"->row=mutableListOf()
                    "si"->value.clear()
                    "c"->{
                        val col=a.getValue("r").takeWhile{it in 'A'..'Z'}
                        require(col.length in 1..2)
                        val index=col.fold(0){n,c->26*n+(c-'A'+1)}
                        require(index in row.size+1..64)
                        while(row.size<index-1)row.add("")
                        type=a.getValue("t")?:"n"
                        require(type in setOf("n","s","inlineStr","str","d"))
                        value.clear()
                    }
                    "t","v"->collecting=true
                }
            }
            override fun characters(ch:CharArray,start:Int,length:Int){
                if(collecting){require(value.length+length<=4096);value.append(ch,start,length)}
            }
            override fun endElement(uri:String,key:String,q:String){
                when(key){
                    "t","v"->collecting=false
                    "si"->strings.add(value.toString())
                    "c"->row.add((if(type=="s")strings[value.toString().toInt()] else value.toString()).trim())
                    "row"->if(row.any{it.isNotBlank()}){
                        require(result.size<1001){"Limit each import to 1,000 rows"}
                        result.add(row)
                    }
                }
            }
        }
        if("xl/sharedStrings.xml" in xml)parse("xl/sharedStrings.xml",reader)
        parse("xl/worksheets/sheet1.xml",reader)
        return result.map{it+List((result.first().size-it.size).coerceAtLeast(0)){""}}
    }
}
