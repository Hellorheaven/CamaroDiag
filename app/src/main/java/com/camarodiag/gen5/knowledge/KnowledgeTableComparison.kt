package com.camarodiag.gen5.knowledge

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import org.json.JSONObject

/** Reviewed read-only engineering comparison. Both images must be known
 * generic objects, and a reviewed definition must bind their exact pair. */
internal object KnowledgeTableComparison {
    enum class Status { NO_REVIEWED_PAIR, UNKNOWN_CANDIDATE, AMBIGUOUS_CANDIDATE, REVIEWED_PAIR }
    enum class TableStatus { ALIGNED, AXES_UNALIGNED, INVALID_NUMERIC_DATA }
    enum class Type(val width:Int){ U8(1),S8(1),U16(2),S16(2),U32(4),S32(4),F32(4) }
    data class Encoding(val offset:Int,val type:Type,val little:Boolean,val scaleNumerator:Int,val biasNumerator:Int,val denominator:Int)
    data class Field(val unit:String,val reference:Encoding,val candidate:Encoding)
    data class Table(val id:String,val name:KnowledgeText,val rows:Int,val columns:Int,val values:Field,val xAxis:Field?,val yAxis:Field?)
    data class PairDefinition(val id:String,val referenceBindingId:String,val candidateBindingId:String,val referenceSize:Int,val candidateSize:Int,
        val sourceIds:List<String>,val tables:List<Table>)
    data class FieldReport(val unit:String,val count:Int,val changedCount:Int,val referenceMin:Double,val referenceMax:Double,val candidateMin:Double,val candidateMax:Double,
        val minDelta:Double,val maxDelta:Double)
    data class TableReport(val id:String,val name:KnowledgeText,val rows:Int,val columns:Int,val status:TableStatus,
        val xAxis:FieldReport?,val yAxis:FieldReport?,val values:FieldReport?)
    data class Report(val status:Status,val tables:List<TableReport> = emptyList(),val sourceIds:List<String> = emptyList()){
        val candidateDigestMatched get()=status==Status.REVIEWED_PAIR
        val physicalOriginVerified get()=false
        val executionAuthorized get()=false
    }
    private val idPattern=Regex("[a-z0-9][a-z0-9.-]{0,63}")
    private val bindingPattern=Regex("asset-ref\\.[a-f0-9]{64}")
    private val privatePattern=Regex("(?i)[\\p{C}\\p{Zl}\\p{Zp}]|@|https?://|\\b[A-HJ-NPR-Z0-9]{17}\\b|\\b[0-9]{6,}\\b")
    private fun JSONObject.exact(vararg keys:String){require(this.keys().asSequence().toSet()==keys.toSet())}
    private fun JSONObject.int(key:String,min:Int,max:Int):Int{
        val n=get(key);require(n is Int||n is Long)
        return (n as Number).toLong().also{require(it in min.toLong()..max.toLong())}.toInt()
    }
    private fun JSONObject.text(key:String,max:Int):String{
        val s=get(key) as? String?:error("Invalid definition text")
        require(s.length in 1..max&&s.trim()==s&&Normalizer.normalize(s,Normalizer.Form.NFC)==s&&!privatePattern.containsMatchIn(s))
        return s
    }
    private fun encoding(o:JSONObject,count:Int,size:Int):Encoding{
        o.exact("offset","type","endian","scaleNumerator","biasNumerator","denominator")
        val type=Type.valueOf(o.getString("type"));val endian=o.getString("endian")
        require(endian in setOf("LE","BE"))
        val offset=o.int("offset",0,size-1)
        val scale=o.int("scaleNumerator",-1000000000,1000000000)
        require(scale!=0&&offset.toLong()+count.toLong()*type.width<=size.toLong())
        return Encoding(offset,type,endian=="LE",scale,o.int("biasNumerator",-1000000000,1000000000),o.int("denominator",1,1000000000))
    }
    private fun field(o:JSONObject,count:Int,a:Int,b:Int):Field{
        o.exact("unit","reference","candidate")
        return Field(o.text("unit",32),encoding(o.getJSONObject("reference"),count,a),encoding(o.getJSONObject("candidate"),count,b))
    }
    private fun axis(o:JSONObject,key:String,count:Int,a:Int,b:Int)=if(o.isNull(key))null else field(o.getJSONObject(key),count,a,b)
    fun parse(root:JSONObject,catalog:KnowledgeAssetCatalog):List<PairDefinition>{
        if(!root.has("ecu_table_pairs"))return emptyList()
        val rows=root.getJSONArray("ecu_table_pairs");require(rows.length()<=10000)
        val bindings=catalog.bindings.associateBy{it.id};val objects=catalog.objects.associateBy{it.id};val refs=catalog.references.associateBy{it.id}
        fun resolve(id:String,size:Int):Pair<AssetObject,List<AssetReference>>{
            require(bindingPattern.matches(id))
            val binding=bindings.getValue(id)
            val obj=objects.getValue(binding.objectId)
            require(binding.kind=="calibration"&&binding.format=="bin"&&obj.size==size)
            return obj to binding.references.map{refs.getValue(it)}
        }
        fun sameController(a:AssetReference,b:AssetReference)=a.hardware!=null&&a.os!=null&&
            a.manufacturer==b.manufacturer&&a.family==b.family&&a.module==b.module&&a.hardware==b.hardware&&a.os==b.os&&
            a.variantIds.any{it in b.variantIds}
        return (0 until rows.length()).map{i->
            val o=rows.getJSONObject(i)
            o.exact("id","schema","referenceBindingId","candidateBindingId","referenceSize","candidateSize","sourceIds","tables","executionAuthorized")
            require(o.get("schema")=="camarodiag-reviewed-table-pair-v1"&&o.get("executionAuthorized")==false)
            val a=o.getString("referenceBindingId");val b=o.getString("candidateBindingId")
            val aSize=o.int("referenceSize",1,KnowledgeAssetCrypto.MAX);val bSize=o.int("candidateSize",1,KnowledgeAssetCrypto.MAX)
            val (ao,ar)=resolve(a,aSize);val (bo,br)=resolve(b,bSize)
            val allowed=ar.flatMap{left->br.filter{right->sameController(left,right)}.flatMap{right->left.sourceIds.intersect(right.sourceIds.toSet())}}.toSet()
            require(a!=b&&ao.id!=bo.id&&allowed.isNotEmpty())
            val s=o.getJSONArray("sourceIds");require(s.length() in 1..8)
            val sources=(0 until s.length()).map{s.get(it) as? String?:error("Invalid source")}
            require(sources==sources.distinct().sorted()&&sources.all{it in allowed&&it.matches(Regex("[a-z0-9][a-z0-9.-]{0,159}"))&&
                !Regex("\\b[A-HJ-NPR-Z0-9]{17}\\b",RegexOption.IGNORE_CASE).containsMatchIn(it)})
            val t=o.getJSONArray("tables");require(t.length() in 1..128)
            var cells=0
            val tables=(0 until t.length()).map{j->
                val row=t.getJSONObject(j);row.exact("id","name","rows","columns","values","xAxis","yAxis")
                val id=row.getString("id");require(idPattern.matches(id)&&!Regex("\\b[A-HJ-NPR-Z0-9]{17}\\b",RegexOption.IGNORE_CASE).containsMatchIn(id))
                val name=row.getJSONObject("name");name.exact("fr","en")
                val nr=row.int("rows",1,256);val nc=row.int("columns",1,256)
                val n=nr*nc;cells+=n;require(n<=4096&&cells<=65536)
                Table(id,KnowledgeText(name.text("fr",100),name.text("en",100)),nr,nc,field(row.getJSONObject("values"),n,aSize,bSize),
                    axis(row,"xAxis",nc,aSize,bSize),axis(row,"yAxis",nr,aSize,bSize))
            }
            require(tables.map{it.id}==tables.map{it.id}.distinct().sorted())
            val body=JSONObject(o.toString()).also{it.remove("id")}
            val id="table-pair."+KnowledgeAssetCrypto.hash(KnowledgeAssetParser.canonical(body).toByteArray(Charsets.UTF_8))
            require(o.get("id")==id)
            PairDefinition(id,a,b,aSize,bSize,sources,tables)
        }.also{require(it.map{r->r.referenceBindingId to r.candidateBindingId}.distinct().size==it.size)}
    }
    private class InvalidNumeric:RuntimeException()
    private fun read(bytes:ByteBuffer,e:Encoding,i:Int):Double{
        val offset=e.offset+i*e.type.width
        bytes.order(if(e.little)ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
        val raw=when(e.type){
            Type.U8->(bytes.get(offset).toInt() and 0xff).toDouble()
            Type.S8->bytes.get(offset).toDouble()
            Type.U16->(bytes.getShort(offset).toInt() and 0xffff).toDouble()
            Type.S16->bytes.getShort(offset).toDouble()
            Type.U32->(bytes.getInt(offset).toLong() and 0xffffffffL).toDouble()
            Type.S32->bytes.getInt(offset).toDouble()
            Type.F32->bytes.getFloat(offset).toDouble()
        }
        val value=raw*(e.scaleNumerator.toDouble()/e.denominator)+e.biasNumerator.toDouble()/e.denominator
        if(!value.isFinite())throw InvalidNumeric()
        return value
    }
    private fun compare(a:ByteBuffer,b:ByteBuffer,f:Field,n:Int,guard:()->Unit,axis:Boolean=false):FieldReport{
        var changed=0;var low=Double.POSITIVE_INFINITY;var high=Double.NEGATIVE_INFINITY
        var referenceMin=Double.POSITIVE_INFINITY;var referenceMax=Double.NEGATIVE_INFINITY
        var minDelta=Double.POSITIVE_INFINITY;var maxDelta=Double.NEGATIVE_INFINITY
        var previousLeft=0.0;var previousRight=0.0;var leftDirection=0.0;var rightDirection=0.0
        for(i in 0 until n){
            if(i%256==0)guard()
            val x=read(a,f.reference,i);val y=read(b,f.candidate,i);val delta=y-x
            if(!delta.isFinite())throw InvalidNumeric()
            if(axis&&i>0){
                val ld=kotlin.math.sign(x-previousLeft);val rd=kotlin.math.sign(y-previousRight)
                if(ld==0.0||rd==0.0||i>1&&(ld!=leftDirection||rd!=rightDirection))throw InvalidNumeric()
                leftDirection=ld;rightDirection=rd
            }
            previousLeft=x;previousRight=y
            if(x!=y)changed++
            referenceMin=minOf(referenceMin,x);referenceMax=maxOf(referenceMax,x)
            low=minOf(low,y);high=maxOf(high,y);minDelta=minOf(minDelta,delta);maxDelta=maxOf(maxDelta,delta)
        }
        return FieldReport(f.unit,n,changed,referenceMin,referenceMax,low,high,minDelta,maxDelta)
    }
    fun identityHints(catalog:KnowledgeAssetCatalog,bindingId:String,reference:ByteArray,local:ByteArray,guard:()->Unit={}):KnowledgeTableIdentity.Report =
        identityObservations(catalog,bindingId,reference,local,guard){_,_,_->}
    fun identityObservations(catalog:KnowledgeAssetCatalog,bindingId:String,reference:ByteArray,local:ByteArray,guard:()->Unit,
        observe:(KnowledgeTableIdentity.Definition,KnowledgeTableIdentity.MatchKind,List<KnowledgeTableIdentity.Field>)->Unit):KnowledgeTableIdentity.Report{
        val pairs=catalog.tablePairs.filter{it.referenceBindingId==bindingId||it.candidateBindingId==bindingId}.sortedBy{it.id}
        val definitions=linkedSetOf<KnowledgeTableIdentity.Definition>()
        if(pairs.isNotEmpty()){
            val obj=catalog.objectFor(bindingId)
            require(obj.size==reference.size&&KnowledgeAssetCrypto.hash(reference)==obj.sha256)
            for(pair in pairs){
                guard()
                val reverse=pair.candidateBindingId==bindingId
                fun field(f:Field,n:Int,role:String):KnowledgeTableIdentity.Field{
                    val e=if(reverse)f.candidate else f.reference
                    return KnowledgeTableIdentity.Field(e.offset,n*e.type.width,role)
                }
                for(t in pair.tables){
                    val fields=mutableListOf(field(t.values,t.rows*t.columns,"values"))
                    t.xAxis?.let{fields.add(field(it,t.columns,"x"))}
                    t.yAxis?.let{fields.add(field(it,t.rows,"y"))}
                    definitions.add(KnowledgeTableIdentity.Definition(t.name,t.rows,t.columns,fields,
                        (t.columns==1||t.xAxis!=null)&&(t.rows==1||t.yAxis!=null),t.id))
                }
            }
        }
        return KnowledgeTableIdentity.inspectObserved(reference,local,definitions.toList(),guard,observe)
    }
    fun compare(catalog:KnowledgeAssetCatalog,bindingId:String,reference:ByteArray,local:ByteArray,guard:()->Unit={}):Report{
        guard();require(reference.size in 1..KnowledgeAssetCrypto.MAX&&local.size in 1..KnowledgeAssetCrypto.MAX)
        val pairs=catalog.tablePairs.filter{it.referenceBindingId==bindingId||it.candidateBindingId==bindingId}
        if(pairs.isEmpty())return Report(Status.NO_REVIEWED_PAIR)
        val obj=catalog.objectFor(bindingId)
        require(obj.size==reference.size&&KnowledgeAssetCrypto.hash(reference)==obj.sha256)
        guard()
        val digest=KnowledgeAssetCrypto.hash(local);guard()
        val matches=pairs.map{it to (it.candidateBindingId==bindingId)}.filter{(pair,reverse)->
            val size=if(reverse)pair.referenceSize else pair.candidateSize
            val id=if(reverse)pair.referenceBindingId else pair.candidateBindingId
            size==local.size&&catalog.objectFor(id).sha256==digest
        }
        if(matches.isEmpty())return Report(Status.UNKNOWN_CANDIDATE)
        if(matches.size!=1)return Report(Status.AMBIGUOUS_CANDIDATE)
        // Different catalogue aliases may point at exactly the same two
        // byte images. Do not select one review while hiding another review
        // of the same pair under a different binding.
        val bindings=catalog.bindings.associateBy{it.id}
        val (pair,reverse)=matches.single()
        val candidateId=if(reverse)pair.referenceBindingId else pair.candidateBindingId
        val candidateObject=bindings[candidateId]?.objectId?:return Report(Status.UNKNOWN_CANDIDATE)
        val pairObjects=setOf(obj.id,candidateObject)
        val reviews=catalog.tablePairs.count{review->
            guard()
            val left=bindings[review.referenceBindingId]?.objectId
            val right=bindings[review.candidateBindingId]?.objectId
            left!=null&&right!=null&&left!=right&&left in pairObjects&&right in pairObjects
        }
        if(reviews!=1)return Report(Status.AMBIGUOUS_CANDIDATE)
        val a=ByteBuffer.wrap(reference);val b=ByteBuffer.wrap(local)
        fun orient(field:Field):Field=if(reverse)Field(field.unit,field.candidate,field.reference)else field
        val reports=pair.tables.map{original->
            val t=original.copy(values=orient(original.values),xAxis=original.xAxis?.let{orient(it)},yAxis=original.yAxis?.let{orient(it)})
            guard()
            try{
                val x=t.xAxis?.let{compare(a,b,it,t.columns,guard,true)}
                val y=t.yAxis?.let{compare(a,b,it,t.rows,guard,true)}
                val aligned=(t.columns==1||x?.changedCount==0)&&(t.rows==1||y?.changedCount==0)&&
                    (x==null||x.changedCount==0)&&(y==null||y.changedCount==0)
                TableReport(t.id,t.name,t.rows,t.columns,if(aligned)TableStatus.ALIGNED else TableStatus.AXES_UNALIGNED,
                    x,y,if(aligned)compare(a,b,t.values,t.rows*t.columns,guard)else null)
            }catch(_:InvalidNumeric){TableReport(t.id,t.name,t.rows,t.columns,TableStatus.INVALID_NUMERIC_DATA,null,null,null)}
        }
        guard();return Report(Status.REVIEWED_PAIR,reports,pair.sourceIds.toList())
    }
}
