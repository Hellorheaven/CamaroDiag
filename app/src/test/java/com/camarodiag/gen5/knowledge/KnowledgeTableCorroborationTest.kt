package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class KnowledgeTableCorroborationTest {
    private val fields=listOf(KnowledgeTableIdentity.Field(24,64,"values"),
        KnowledgeTableIdentity.Field(4,8,"x"),KnowledgeTableIdentity.Field(96,8,"y"))
    private val scope=KnowledgeTableCorroboration.Scope("Fixture","Family","ECM","HW","OS",listOf("variant.fixture"))
    private val base=KnowledgeTableCorroboration.Observation("fixture.grid",KnowledgeText("Grille fictive","Synthetic grid"),
        8,8,KnowledgeTableIdentity.MatchKind.EXACT,fields)
    private fun ref(id:String,rows:List<KnowledgeTableCorroboration.Observation>,scope:KnowledgeTableCorroboration.Scope=this.scope,truncated:Boolean=false)=
        KnowledgeTableCorroboration.Reference(id,scope,rows,truncated)
    @Test fun familyAndFuelSelectionRequiresReviewedUnrestrictedCatalogueScope(){
        fun ref(id:String,family:String,fuel:String,restricted:Boolean=false)=AssetReference(id,"calibration","bin","GM",family,"ECM",
            "HW",null,"OS",emptyList(),listOf(AssetVariant("Chevrolet","Camaro",2012,2012,listOf(fuel),"LFX",scopeRestricted=restricted)),
            emptyList(),"manufacturer",listOf("variant."+family))
        val refs=listOf(ref("a","E39","gasoline"),ref("b","E39","gasoline"),ref("c","E39A","e85"),
            ref("d","E39A","e85"),ref("e","E39","diesel",true),ref("f","E39","diesel",true))
        val objects=refs.mapIndexed{i,_->val h=(i+1).toString().repeat(64)
            AssetObject("object."+h,h,128,1,1,"fixture","0".repeat(64),157,"0".repeat(32))}
        val bindings=refs.mapIndexed{i,r->AssetBinding("link"+i,objects[i].id,"calibration","bin","manufacturer",listOf(r.id))}
        val pairs=listOf(0,2,4).map{i->KnowledgeTableComparison.PairDefinition("pair"+i,bindings[i].id,bindings[i+1].id,
            128,128,emptyList(),emptyList())}
        val catalog=KnowledgeAssetCatalog(refs,objects,bindings,tablePairs=pairs)
        val context=KnowledgeContext("Chevrolet","Camaro",2012,"LFX")
        assertEquals(listOf(KnowledgeTableCorroboration.Selection("E39","gasoline",2),
            KnowledgeTableCorroboration.Selection("E39A","e85",2)),KnowledgeTableCorroboration.selections(catalog,context))
        val result=KnowledgeTableCorroboration.identifyEligibleForFamily(catalog,ByteArray(128),context,"gasoline","E39"){}
        assertEquals(2,result.comparisonCandidateCount)
        assertTrue(result.comparisonCandidates.all{it.referenceId in setOf("a","b")})
        assertTrue(KnowledgeTableCorroboration.identifyEligibleForFamily(catalog,ByteArray(128),context,"gasoline","E39A"){}.comparisonCandidates.isEmpty())
        for(invalid in listOf(refs[0].copy(manufacturer="Other"),refs[0].copy(module="TCM"),
            refs[0].copy(hardware="UNKNOWN"),refs[0].copy(os="N/A"),refs[0].copy(format="zip"))){
            val changed=catalog.copy(references=listOf(invalid)+refs.drop(1))
            val selection=KnowledgeTableCorroboration.selections(changed,context)
            assertEquals(1,selection.single{it.family=="E39"}.uniqueObjects)
            val eligible=KnowledgeTableCorroboration.identifyEligibleForFamily(changed,ByteArray(128),context,"gasoline","E39"){}
            assertEquals(listOf("b"),eligible.comparisonCandidates.map{it.referenceId})
        }
    }

    @Test fun equivalentAxisOrderingDoesNotCreateCompetingLocations(){
        val reordered=base.copy(fields=listOf(fields[0],fields[2],fields[1]))
        val report=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base)),ref("b",listOf(reordered))))
        val row=report.rows.single()
        assertEquals(1,row.locationCount)
        assertEquals(2,row.bestLocationReferenceCount)
        assertEquals(KnowledgeTableCorroboration.SupportLevel.REPEATED_FULL,row.supportLevel)
    }

    @Test fun sameGeometryCountsDistinctObjectsOnly(){
        val r=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base,base)),
            ref("b",listOf(base.copy(kind=KnowledgeTableIdentity.MatchKind.AXES)))))
        val row=r.rows.single()
        assertEquals(KnowledgeTableCorroboration.Status.CONCORDANT,row.status)
        assertEquals(1,row.locationCount);assertEquals(2,row.referenceCount);assertEquals(2,row.bestLocationReferenceCount)
        assertFalse(row.exactCorroborated);assertFalse(r.independentSourcesVerified);assertFalse(r.tableDefinitionsVerified)
        assertFalse(r.executionAuthorized);assertFalse(r.publicationAuthorized)
        assertFalse(r.toString().contains("offset="));assertFalse(r.toString().contains("objectId="))
    }
    @Test fun competingLocationsAreNotMerged(){
        val shifted=base.copy(fields=fields.map{it.copy(offset=it.offset+120)})
        val r=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base,shifted)),ref("b",listOf(base)),ref("c",listOf(shifted))))
        val row=r.rows.single()
        assertEquals(KnowledgeTableCorroboration.Status.MULTIPLE_LOCATIONS,row.status)
        assertEquals(2,row.locationCount);assertEquals(3,row.referenceCount);assertEquals(2,row.bestLocationReferenceCount)
        assertTrue(row.exactCorroborated)
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base)),ref("a",listOf(base))))
        }
    }
    @Test fun documentaryIdentityScopeAndAxisRoleRemainDistinct(){
        val swapped=base.copy(fields=listOf(fields[0],fields[1].copy(offset=96),fields[2].copy(offset=4)))
        val r=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base)),ref("b",listOf(swapped)),
            ref("c",listOf(base),scope.copy(os="OTHER")),ref("d",listOf(base.copy(tableId="fixture.other")))))
        assertEquals(3,r.rows.size)
        assertEquals(1,r.rows.count{it.status==KnowledgeTableCorroboration.Status.MULTIPLE_LOCATIONS})
        assertTrue(r.rows.all{it.bestLocationReferenceCount==1})
    }
    @Test fun coverageAndLimits(){
        val r=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base),truncated=true),ref("b",emptyList()),
            KnowledgeTableCorroboration.Reference("c",null)))
        assertEquals(2,r.analyzedReferenceCount);assertEquals(1,r.partialReferenceCount);assertEquals(1,r.unavailableReferenceCount)
        assertEquals(KnowledgeTableCorroboration.Status.SINGLE_REFERENCE,r.rows.single().status)
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeTableCorroboration.summarize(List(5){ref(it.toString(),emptyList())})
        }
    }
    @Test fun complementarySupportRequiresDifferentBinariesAndNoCompetingLocation(){
        val axes=base.copy(kind=KnowledgeTableIdentity.MatchKind.AXES)
        val values=base.copy(kind=KnowledgeTableIdentity.MatchKind.VALUES)
        val complement=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(axes)),ref("b",listOf(values)))).rows.single()
        assertTrue(complement.complementaryPartial);assertFalse(complement.exactCorroborated)
        assertEquals(KnowledgeTableCorroboration.SupportLevel.COMPLEMENTARY_PARTIAL,complement.supportLevel)
        val isolated=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(axes,values)))).rows.single()
        assertFalse(isolated.complementaryPartial)
        assertEquals(KnowledgeTableCorroboration.SupportLevel.ISOLATED,isolated.supportLevel)
        val full=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base)),ref("b",listOf(base)))).rows.single()
        assertEquals(KnowledgeTableCorroboration.SupportLevel.REPEATED_FULL,full.supportLevel)
        val shifted=base.copy(fields=fields.map{it.copy(offset=it.offset+120)})
        val competing=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base)),ref("b",listOf(base)),ref("c",listOf(shifted)))).rows.single()
        assertTrue(competing.exactCorroborated)
        assertEquals(KnowledgeTableCorroboration.SupportLevel.COMPETING,competing.supportLevel)
        val invalid=isolated.copy(complementaryPartial=true)
        val report=KnowledgeTableCorroboration.Result(150,1,1,1,1,
            KnowledgeTableCorroboration.Report(1,0,0,listOf(invalid)))
        assertThrows(IllegalArgumentException::class.java){KnowledgeTableCorroboration.validate(report)}
    }
    @Test fun detachedReportRejectsImpossibleCoverageAndSupport(){
        val summary=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base)),ref("b",listOf(base)),
            KnowledgeTableCorroboration.Reference("c",null)))
        val report=KnowledgeTableCorroboration.Result(150,9,9,3,3,summary)
        assertEquals(report,KnowledgeTableCorroboration.validate(report))
        val row=summary.rows.single()
        for(bad in listOf(row.copy(referenceCount=3),row.copy(bestLocationReferenceCount=1),
            row.copy(status=KnowledgeTableCorroboration.Status.MULTIPLE_LOCATIONS),
            row.copy(locationCount=0))){
            assertThrows(IllegalArgumentException::class.java){
                KnowledgeTableCorroboration.validate(report.copy(summary=summary.copy(rows=listOf(bad))))
            }
        }
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeTableCorroboration.validate(report.copy(attemptedCount=4))
        }
        assertThrows(IllegalArgumentException::class.java){
            KnowledgeTableCorroboration.validate(report.copy(summary=summary.copy(partialReferenceCount=3)))
        }
    }
    @Test fun labelsAndFieldBoundsAreCheckedBeforeLocalChat(){
        val summary=KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base))))
        val report=KnowledgeTableCorroboration.Result(150,1,1,1,1,summary)
        assertEquals(1,summary.supportCounts.getValue(KnowledgeTableCorroboration.SupportLevel.ISOLATED))
        assertEquals(summary.rows.size,summary.supportCounts.values.sum())
        for(label in listOf(" private ","Private@example.invalid","https://example.invalid","12345678","Line\nBreak","e\u0301")){
            val name=KnowledgeText(base.name.fr,label)
            assertThrows(IllegalArgumentException::class.java){KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(base.copy(name=name)))))}
            assertThrows(IllegalArgumentException::class.java){KnowledgeTableCorroboration.validate(report.copy(summary=summary.copy(rows=listOf(summary.rows.single().copy(name=name)))))}
        }
        val invalid=base.copy(fields=listOf(KnowledgeTableIdentity.Field(KnowledgeAssetDownload.MOBILE_MAX,1,"values")))
        assertThrows(IllegalArgumentException::class.java){KnowledgeTableCorroboration.summarize(listOf(ref("a",listOf(invalid))))}
    }
    @Test fun realMatcherEventsConvergeDespiteDifferentReferencePositions(){
        val a=ByteArray(112){238.toByte()}
        for(i in 0 until 64)a[24+i]=(i+1).toByte()
        for(i in 0 until 8){a[4+i]=(100+i).toByte();a[96+i]=(150+i).toByte()}
        val b=ByteArray(130);a.copyInto(b,13);b[43]=200.toByte()
        val local=ByteArray(150);a.copyInto(local,27)
        fun events(reference:ByteArray,shift:Int):List<KnowledgeTableCorroboration.Observation>{
            val observations=mutableListOf<KnowledgeTableCorroboration.Observation>()
            val d=KnowledgeTableIdentity.Definition(base.name,8,8,fields.map{it.copy(offset=it.offset+shift)},true,base.tableId)
            val report=KnowledgeTableIdentity.inspectObserved(reference,local,listOf(d),{}){
                definition,kind,ranges->observations.add(base.copy(kind=kind,fields=ranges))
            }
            assertFalse(report.toString().contains("offset="))
            return observations
        }
        val r=KnowledgeTableCorroboration.summarize(listOf(ref("a",events(a,0)),ref("b",events(b,13))))
        assertEquals(KnowledgeTableCorroboration.Status.CONCORDANT,r.rows.single().status)
        assertEquals(2,r.rows.single().bestLocationReferenceCount)
        assertFalse(r.rows.single().exactCorroborated)
    }
}
