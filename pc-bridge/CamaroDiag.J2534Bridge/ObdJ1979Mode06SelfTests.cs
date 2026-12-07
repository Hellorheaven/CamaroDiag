namespace CamaroDiag.J2534Bridge;

/// <summary>Offline SAE J1979 Mode 06 CAN vectors; no adapter or vehicle.</summary>
internal static class ObdJ1979Mode06SelfTests
{
    internal static int Run()
    {
        var checks = 0;
        void Check(bool ok, string name)
        {
            checks++;
            if (!ok) throw new InvalidOperationException("J1979 Mode 06: " + name);
        }
        void Reject<T>(Action action, string name) where T : Exception
        {
            var rejected = false;
            try { action(); }
            catch (T) { rejected = true; }
            Check(rejected, name);
        }

        for(int mid=1;mid<=255;mid++){
            if(mid%32==0)continue;
            for(int tid=0;tid<=255;tid++)foreach(byte uasid in new byte[]{0x0A,0x10,0x24,0xFF}){
                bool match=(mid>=1&&mid<=16&&((tid is 1 or 2 or 3 or 4 or 7 or 8)&&uasid==0x0A||
                    (tid is 5 or 6 or 9 or 10)&&uasid==0x10))||
                    (mid>=0xA2&&mid<=0xAD&&(tid is 11 or 12)&&uasid==0x24);
                string expected=tid is >=1 and <=12?(match?"STANDARD_MATCHED":"STANDARD_UNMATCHED"):
                    tid is >=0x80 and <=0xFE?"MANUFACTURER_DEFINED":"RESERVED";
                Check(ObdJ1979Mode06.TestIdentity2011((byte)mid,(byte)tid,uasid)==expected,"C2 identity classification");
            }
        }
        Check(ObdJ1979Mode06.TestIdentity2011(0,1,0x0A)=="INVALID"&&
            ObdJ1979Mode06.TestIdentity2011(0x20,1,0x0A)=="INVALID","Availability is not a test");
        var identityMismatch=ObdJ1979Interpretation.Interpret([6,0xAE],
            Convert.FromHexString("46AE0B2400020000000A")).Description;
        Check(identityMismatch.Contains("TEST_IDENTITY_2011=STANDARD_UNMATCHED")&&
            identityMismatch.Contains("test_2011=UNMATCHED"),"Out-of-scope standard TID remains raw evidence");
        Check(ObdJ1979Interpretation.Interpret([6,1],Convert.FromHexString("4601802400020000000A")).Description
            .Contains("TEST_IDENTITY_2011=MANUFACTURER_DEFINED"),"OEM identity explicit");
        Check(ObdJ1979Interpretation.Interpret([6,1],Convert.FromHexString("4601FFFF00020000000A")).Description
            .Contains("TEST_IDENTITY_2011=RESERVED"),"Reserved identity explicit");
        Check(Enumerable.Range(0,256).Count(i=>ObdJ1979Mode06.MonitorKey2011((byte)i)!=null)==86,
            "2011 D1 MID identities");
        foreach(var (id,key) in new (byte,string)[]{
            (0x35,"vvt-b1"),
            (0x36,"vvt-b2"),
            (0x37,"vvt-b3"),
            (0x38,"vvt-b4"),
            (0x85,"boost-pressure-control-b1"),
            (0x86,"boost-pressure-control-b2"),
            (0x90,"nox-adsorber-b1"),
            (0x91,"nox-adsorber-b2"),
            (0x98,"nox-scr-catalyst-b1"),
            (0x99,"nox-scr-catalyst-b2"),
            (0xAE,"misfire-cylinder-13"),
            (0xAF,"misfire-cylinder-14"),
            (0xB0,"misfire-cylinder-15"),
            (0xB1,"misfire-cylinder-16"),
            (0xB2,"pm-filter-b1"),
            (0xB3,"pm-filter-b2"),
        })Check(ObdJ1979Mode06.MonitorKey(id)==null&&ObdJ1979Mode06.MonitorKey2011(id)==key,
            "2011 additions do not alter historical labels");
        Check(ObdJ1979Mode06.MonitorKey2011(0x10)=="exhaust-gas-b4-s4"&&
            ObdJ1979Mode06.MonitorKey2011(0x50)=="exhaust-gas-heater-b4-s4"&&
            ObdJ1979Mode06.MonitorKey2011(0xE1)==null,"2011 generic exhaust sensor families");
        for(byte mid=0xAE;mid<=0xB1;mid++)
            Check(ObdJ1979Mode06.TestKey2011(mid,0x0B,0x24)==null&&
                ObdJ1979Mode06.TestKey2011(mid,0x0C,0x24)==null,"No counter extrapolation to cylinders 13–16");
        Check(ObdJ1979Mode06.TestKey2011(1,1,0x0A)=="rich-lean-threshold"&&
            ObdJ1979Mode06.TestKey2011(1,5,0x10)=="rich-lean-time"&&
            ObdJ1979Mode06.TestKey2011(1,1,0x10)==null&&ObdJ1979Mode06.TestKey2011(1,5,0x0A)==null,
            "2011 C2 voltage/time scaling ID");
        var cylinder16=ObdJ1979Interpretation.Interpret([6,0xB1],
            Convert.FromHexString("46B10B2400020000000A")).Description;
        Check(cylinder16.Contains("monitor_2011=misfire-cylinder-16")&&!cylinder16.Contains("test=misfire-ewma"),
            "2011 identity alone does not establish standard test");
        Check(Enumerable.Range(0,256).Count(i=>ObdJ1979Mode06.MonitorKey((byte)i)!=null)==70,
            "Historical MID catalogue count");
        Check(ObdJ1979Mode06.MonitorKey(0x10)=="o2-b4-s4"&&
            ObdJ1979Mode06.MonitorKey(0x50)=="o2-heater-b4-s4"&&
            ObdJ1979Mode06.MonitorKey(0x3C)=="evap-leak-020in"&&
            ObdJ1979Mode06.MonitorKey(0xAD)=="misfire-cylinder-12",
            "Historical monitor family and ordinal boundaries");
        Check(new byte[]{0,0x20,0xAE,0xE1,0xFF}.All(i=>ObdJ1979Mode06.MonitorKey(i)==null),
            "No fabricated identity for bitmap or unknown monitor");

        Check(Enumerable.Range(0,256).Count(i=>ObdJ1979Mode06.TestKey(1,(byte)i,0x0B)!=null)==10,
            "Historical oxygen sensor TIDs");
        Check(ObdJ1979Mode06.TestKey(0xA2,0x0B,0x24)=="misfire-ewma"&&
            ObdJ1979Mode06.TestKey(0xAD,0x0C,0x24)=="misfire-cycle-count",
            "Cylinder-specific misfire TIDs");
        Check(ObdJ1979Mode06.TestKey(0x21,1,0x0B)==null&&
            ObdJ1979Mode06.TestKey(0xA1,0x0B,0x24)==null&&
            ObdJ1979Mode06.TestKey(0xA2,0x0C,0xFF)==null&&
            ObdJ1979Mode06.TestKey(1,0x80,0x0B)==null,
            "No out-of-context or invented OEM names");
        Check(ObdJ1979Mode06.TestNamespace(0x0C)=="STANDARD_2006"&&
            ObdJ1979Mode06.TestNamespace(0xFE)=="MANUFACTURER_DEFINED_2006"&&
            ObdJ1979Mode06.TestNamespace(0xFF)=="RESERVED_2006",
            "Versioned historical TID namespaces");

        var noteIndex=0;
        foreach(var (scope,effect) in new (string,string)[]{
            ("2004_CADILLAC_XLR_SRX_4.6_VIN_A","ALTERNATIVE_TID"),
            ("2004_CADILLAC_XLR_SRX_4.6_VIN_A","TEST_UNSUPPORTED_VALUES_INVALID"),
            ("2005_EQUINOX_3.4_F_MALIBU_GRAND_AM_3.5_8","LIMITS_AND_VALUE_DIVIDE_1000"),
            ("2005_EQUINOX_3.4_F_MALIBU_GRAND_AM_3.5_8","VALUE_MULTIPLY_10"),
            ("2007_BUICK_LUCERNE_3.8_VIN_2","TABLE_C6_NOTE_TEXT_6C_MISMATCH_REVIEW_DTC_P0446"),
            ("2006_LUCERNE_4.6_Y_DTS_4.6_Y_OR_9","LIMITS_AND_VALUE_MULTIPLY_4_CLAMP_KPA"),
            ("2007_SOLSTICE_SKY_2.0_VIN_X","CYLINDER_MAPPING_A3_3_A4_4_A5_2"),
            ("2010_LISTED_GM_2.0_OR_3.6_VIN_X","EQUALITY_MAY_BE_FAILURE"),
            ("2010_LISTED_GM_3.6_VIN_X","EQUALITY_MAY_BE_FAILURE"),
            ("2011_CRUZE_1.8_VIN_H","VALUES_MAY_BE_UNAVAILABLE"),
            ("2011_CRUZE_1.8_VIN_H","TEST_UNSUPPORTED_VALUES_INVALID"),
            ("EXACT_3A_C0_31_RESPONSE","EQUALITY_MAY_BE_FAILURE"),
            ("HYBRID_ELECTRIC_THROUGH_2013","VARIANT_SCOPE"),
            ("THROUGH_2016_EXCEPT_2016_COLORADO_CANYON_LKH_LWN","VARIANT_SCOPE"),
            ("2016_COLORADO_CANYON_LKH_LWN","VARIANT_SCOPE"),
            ("2017_AND_LATER","VARIANT_SCOPE"),
            ("2018_AND_LATER","VARIANT_SCOPE"),
            ("2019_AND_LATER","VARIANT_SCOPE"),
            ("2020_AND_LATER","VARIANT_SCOPE"),
            ("2021_AND_LATER","VARIANT_SCOPE"),
            ("2022_AND_LATER","VARIANT_SCOPE"),
        }){
            var note=ObdJ1979Mode06.FindGmNote(++noteIndex);
            Check(note is not null&&note.Scope==scope&&note.Effect==effect,"Documented GM note");
        }
        Check(new[]{-1,0,22,255}.All(n=>ObdJ1979Mode06.FindGmNote(n)==null),"Unknown GM note");
        foreach(var (mid,tid,note,issue) in new (byte,byte,int,string)[]{
            (0x39,0x3B,2,"UASID_NOT_PUBLISHED"),(0x3D,0x6C,5,"NOTE_TID_MISMATCH")
        }){
            var warning=ObdJ1979Mode06.FindGmPairWarning(mid,tid);
            Check(warning is not null&&warning.Footnote==note&&warning.Issue==issue,"Pair-only GM note");
            for(var uasid=0;uasid<256;uasid++){
                Check(ObdJ1979Mode06.FindGmCandidate(mid,tid,(byte)uasid)==null,"No invented GM triple");
                Check(ObdJ1979Mode06.DecodeGmReferenceScale(mid,tid,(byte)uasid,1,0,2)==null,"No invented GM conversion");
            }
            var output=ObdJ1979Interpretation.Interpret([6,mid],
                [0x46,mid,tid,0x11,0,1,0,0,0,2]).Description;
            Check(output.Contains($"GM_PAIR_WARNING={issue}")&&output.Contains($"GM_FOOTNOTE={note}")&&
                output.Contains("GM_APPLICABILITY=UNVERIFIED")&&!output.Contains("GM_CANDIDATE=")&&
                !output.Contains("GM_VALUE="),"Warning without GM applicability or scale");
        }
        Check(ObdJ1979Mode06.FindGmPairWarning(0x39,0x3A)==null&&
            ObdJ1979Mode06.FindGmPairWarning(0x3D,0xC6)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x3D,0xC6,0x11)?.Footnote==5,
            "Do not replace exact C6 triple or remap 6C");
        var equalityConsole=ObdJ1979Interpretation.Interpret([6,0x3A],
            Convert.FromHexString("463AC031006400000064")).Description;
        Check(equalityConsole.Contains("GM_NOTE_EFFECT=EQUALITY_MAY_BE_FAILURE")&&
            equalityConsole.Contains("GM_APPLICABILITY=UNVERIFIED"),"No equality verdict inferred");
        Check(ObdJ1979Mode06.DecodeScale(0x31,100,0,100)?.NumericRelation=="WITHIN",
            "Documentary warning does not change standard arithmetic");
        var additionalIds=Enumerable.Range(0,256).Where(i=>
            ObdJ1979Mode06.DecodeAdditional2011((byte)i,1,0,2)!=null).ToArray();
        Check(additionalIds.SequenceEqual(new[]{0x3A,0x3B,0x3C,0x3D,0x3E,0x3F,0x40,0x41,0x87,0x99,0xAD,0xAE,0xFC}),
            "2011 additional UASID coverage");
        Check(additionalIds.All(i=>ObdJ1979Mode06.DecodeScale((byte)i,1,0,2)==null),
            "Historical portable scaling contract remains unchanged");
        var injectionTiming=ObdJ1979Mode06.DecodeAdditional2011(0x3C,60000,0,65535);
        Check(injectionTiming is {Unit:"us",Definition:ObdJ1979Mode06.Scale2011Definition}&&
            Math.Abs(injectionTiming.Value-6000)<0.000001,"2011 injection timing scale");
        var signedPressure=ObdJ1979Mode06.DecodeAdditional2011(0xFC,65535,32768,32767);
        Check(signedPressure is {Unit:"kPa",NumericRelation:"WITHIN"}&&
            Math.Abs(signedPressure.Value+0.01)<0.000001&&
            Math.Abs(signedPressure.Minimum+327.68)<0.000001,"2011 signed pressure scale");

        Check(ObdJ1979Mode06.FindGmCandidate(0x35,0x9E,0x9C) is
            {Key:"vvt-intake-angle-error",Footnote:8}&&
            ObdJ1979Mode06.FindGmCandidate(0x36,0x9E,0x9C)?.Footnote==9&&
            ObdJ1979Mode06.FindGmCandidate(0x22,0xA1,1)?.Footnote==16,
            "GM reference notes retained");
        Check(ObdJ1979Mode06.FindGmCandidate(1,0x83,5)?.Key=="lambda-dynamic-response"&&
            ObdJ1979Mode06.FindGmCandidate(1,0x83,0x0A)?.Key=="lambda-half-period-low-threshold"&&
            ObdJ1979Mode06.FindGmCandidate(0x3A,0xC0,0x3F)?.Key=="evap-weak-vacuum-volume",
            "GM tests distinguish scaling variants");
        Check(ObdJ1979Mode06.FindGmCandidate(0x35,0x9E,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x37,0x9E,0x9C)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x31,0xAE,0x23)==null&&
            ObdJ1979Mode06.TestKey(0x35,0x9E,0x9C)==null,
            "Ambiguous and nonstandard identifiers not mislabeled");

        Check(ObdJ1979Mode06.FindGmCandidate(0x3D,0xC7,0xFD)?.Key=="vent-restriction-pressure"&&
            ObdJ1979Mode06.FindGmCandidate(0x3D,0xC7,0x31)?.Key=="vent-restriction-volume"&&
            ObdJ1979Mode06.FindGmCandidate(0x3D,0xC6,0x11)?.Footnote==5&&
            ObdJ1979Mode06.FindGmCandidate(0x3D,0xF1,0x20)?.Footnote==16,
            "GM purge monitor distinguishes pressure, volume and applicability");
        Check(ObdJ1979Mode06.FindGmCandidate(0x45,0xD3,0x84)?.Key=="heater-resistance-deviation"&&
            ObdJ1979Mode06.FindGmCandidate(0x45,0xD3,0x11)?.Key=="heater-readiness-duration"&&
            ObdJ1979Mode06.FindGmCandidate(0x42,0x81,0x14)?.Footnote==8,
            "GM heater record interpretation depends on complete triple");
        Check(ObdJ1979Mode06.FindGmCandidate(0x72,0xE4,0xFD)?.Key=="secondary-air-interbank-pressure-difference"&&
            ObdJ1979Mode06.FindGmCandidate(0x81,0x90,0x9C)?.Footnote==21&&
            ObdJ1979Mode06.FindGmCandidate(0x71,0xE4,0xFD)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x48,0xD3,0x84)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x3D,0xC7,0x32)==null,
            "GM air and injection scope without extrapolation");

        for(int cylinder=1;cylinder<=8;cylinder++){
            Check(ObdJ1979Mode06.FindGmCandidate(0x81,(byte)(0x90+(cylinder-1)*2),0x9C)?.Key==$"cylinder{cylinder}-injection-retard"&&
                ObdJ1979Mode06.FindGmCandidate(0x81,(byte)(0x91+(cylinder-1)*2),0x9C)?.Key==$"cylinder{cylinder}-injection-advance",
                "GM cylinder-specific timing angle");
            foreach(var (scale,note) in new (byte,int)[]{(0x3C,14),(0x8F,15)}){
                Check(ObdJ1979Mode06.FindGmCandidate(0x81,(byte)(0xA0+cylinder),scale)?.Key==$"cylinder{cylinder}-injection-advance-time"&&
                    ObdJ1979Mode06.FindGmCandidate(0x81,(byte)(0xD0+cylinder),scale)?.Footnote==note,
                    "GM injection timing scale and applicability");
            }
            Check(ObdJ1979Mode06.FindGmCandidate(0x81,(byte)(0xBF+cylinder),0x24)?.Footnote==20,
                "GM injection timing count");
        }
        Check(ObdJ1979Mode06.FindGmCandidate(0x81,0xF1,0xFB)?.Key=="rail-pressure-negative-deviation"&&
            ObdJ1979Mode06.FindGmCandidate(0x85,0xB3,0x24)?.Key=="underboost-count"&&
            ObdJ1979Mode06.FindGmCandidate(0x85,0xB3,0xFC)?.Key=="underboost-pressure"&&
            ObdJ1979Mode06.FindGmCandidate(0x98,0x95,0x84)?.Footnote==17,
            "GM fuel pressure, boost and SCR definitions");
        Check(ObdJ1979Mode06.FindGmCandidate(0x81,0xA9,0x3C)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x85,0xB3,0xFB)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x98,0x90,0x83)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x98,0x97,0x83)==null&&
            ObdJ1979Mode06.FindGmCandidate(0xA2,0x0B,0x23)==null,
            "Unknown exact GM triplets remain unnamed");

        foreach(var (id,key) in new (int,string)[]{
            (0x01010A,"lambda-rich-to-lean-threshold"),
            (0x01020A,"lambda-lean-to-rich-threshold"),
            (0x01030A,"lambda-switch-low-voltage"),
            (0x01040A,"lambda-switch-high-voltage"),
            (0x010510,"lambda-rich-to-lean-switch-time"),
            (0x010610,"lambda-lean-to-rich-switch-time"),
            (0x01070A,"lambda-cycle-min-voltage"),
            (0x01080A,"lambda-cycle-max-voltage"),
            (0x010A10,"lambda-sensor-period"),
            (0x05010A,"lambda-rich-to-lean-threshold"),
            (0x05020A,"lambda-lean-to-rich-threshold"),
            (0x05030A,"lambda-switch-low-voltage"),
            (0x05040A,"lambda-switch-high-voltage"),
            (0x050510,"lambda-rich-to-lean-switch-time"),
            (0x050610,"lambda-lean-to-rich-switch-time"),
            (0x05070A,"lambda-cycle-min-voltage"),
            (0x05080A,"lambda-cycle-max-voltage"),
            (0x050A10,"lambda-sensor-period"),
            (0x020510,"post-catalyst-rich-to-lean-gradient-time"),
            (0x02070A,"lambda-cycle-min-voltage"),
            (0x02080A,"lambda-cycle-max-voltage"),
            (0x060510,"post-catalyst-rich-to-lean-gradient-time"),
            (0x06070A,"lambda-cycle-min-voltage"),
            (0x06080A,"lambda-cycle-max-voltage"),
        })
        {
            byte mid=(byte)(id>>16),tid=(byte)((id>>8)&255),uasid=(byte)(id&255);
            Check(ObdJ1979Mode06.FindGmCandidate(mid,tid,uasid)?.Key==key&&
                ObdJ1979Mode06.FindGmCandidate(mid,tid,0xFF)==null&&
                ObdJ1979Mode06.TestKey(mid,tid,uasid)!=null,"Exact documented standard lambda reference");
        }
        Check(ObdJ1979Mode06.FindGmCandidate(3,1,0x0A)==null&&
            ObdJ1979Mode06.FindGmCandidate(2,6,0x10)==null&&
            ObdJ1979Mode06.TestKey(2,5,0x10)=="rich-lean-time","SAE keys unchanged and no inferred sensor coverage");

        foreach(var (gmId,gmKey,gmNote) in new (int,string,int?)[]{
            (0x31AE24,"airflow-positive-egr-excessive-variant-unresolved",null),
            (0x31AF24,"airflow-negative-egr-insufficient-variant-unresolved",null),
            (0x3CE00A,"evap-small-leak-test1-variant-unresolved",null),
            (0x3CE10A,"evap-small-leak-test2-variant-unresolved",null),
            (0x3CE2FD,"evap-small-leak-pressure-variant-unresolved",null),
            (0x3CE3FD,"evap-dcv-ldp-leak-pressure-variant-unresolved",null),
            (0x3CE42E,"evap-vent-stuck-open-boolean-variant-unresolved",null),
            (0xA5A524,"cylinder4-misfire-ewma-oem",null),
            (0xA6A524,"cylinder5-misfire-ewma-oem",null),
            (0xA7A524,"cylinder6-misfire-ewma-oem",null),
            (0xA8A524,"cylinder7-misfire-ewma-oem",null),
            (0xA9A524,"cylinder8-misfire-ewma-oem",null),
            (0xAA0B24,"cylinder9-misfire-ewma-calculated",16),
            (0xAA0C24,"cylinder9-misfire-cycle-count-calculated",16),
            (0xAB0B24,"cylinder10-misfire-ewma-calculated",16),
            (0xAB0C24,"cylinder10-misfire-cycle-count-calculated",16),
            (0xAC0B24,"cylinder11-misfire-ewma-calculated",16),
            (0xAC0C24,"cylinder11-misfire-cycle-count-calculated",16),
            (0xAD0B24,"cylinder12-misfire-ewma-calculated",16),
            (0xAD0C24,"cylinder12-misfire-cycle-count-calculated",16),
            (0x989084,"scr-nox-efficiency-variant-unresolved",null),
            (0x989784,"scr-nox-bank1-variant-unresolved",19),
            (0xA20B24,"cylinder1-misfire-ewma-variant-unresolved",null),
            (0xA20C24,"cylinder1-misfire-cycle-count-variant-unresolved",null),
            (0xA30B24,"cylinder2-misfire-ewma-variant-unresolved",null),
            (0xA30C24,"cylinder2-misfire-cycle-count-variant-unresolved",null),
            (0xA40B24,"cylinder3-misfire-ewma-variant-unresolved",null),
            (0xA40C24,"cylinder3-misfire-cycle-count-variant-unresolved",null),
            (0xA50B24,"cylinder4-misfire-ewma-variant-unresolved",null),
            (0xA50C24,"cylinder4-misfire-cycle-count-variant-unresolved",null),
            (0xA60B24,"cylinder5-misfire-ewma-variant-unresolved",null),
            (0xA60C24,"cylinder5-misfire-cycle-count-variant-unresolved",null),
            (0xA70B24,"cylinder6-misfire-ewma-variant-unresolved",null),
            (0xA70C24,"cylinder6-misfire-cycle-count-variant-unresolved",null),
            (0xA80B24,"cylinder7-misfire-ewma-variant-unresolved",null),
            (0xA80C24,"cylinder7-misfire-cycle-count-variant-unresolved",null),
            (0xA90B24,"cylinder8-misfire-ewma-variant-unresolved",null),
            (0xA90C24,"cylinder8-misfire-cycle-count-variant-unresolved",null),
            (0xB2E024,"dpf-post-injection-temperature-low-count",null),
            (0xB2E124,"dpf-post-injection-temperature-high-count",null),
            (0xB2E224,"dpf-hci-injection-temperature-low-count",null),
            (0xB2E324,"dpf-hci-injection-temperature-high-count",null),
            (0xB2E424,"dpf-after-injection-temperature-low-count",null),
            (0xB2E524,"dpf-after-injection-temperature-high-count",null),
            (0xB2F004,"dpf-efficiency-normalized",16),
            (0xB2F017,"dpf-efficiency-pressure",null),
            (0xB2F120,"dpf-regeneration-frequency-ratio",15),
            (0xB2F136,"dpf-regeneration-frequency-mass",14),
            (0xB2F296,"dpf-injector-regeneration-temperature-low",null),
            (0xB2F396,"dpf-injector-regeneration-temperature-high",null),
            (0xB2F496,"dpf-stage1-regeneration-temperature-low",null),
            (0xB2F596,"dpf-stage1-regeneration-temperature-high",null),
            (0xB2F606,"dpf-efficiency-monitor-ratio",16),
            (0xB2F683,"dpf-efficiency-monitor-signed",null),
            (0xB2F724,"dpf-nonfunctional-count",null),
            (0xB2F817,"dpf-differential-pressure-high",16),
            (0xB2F981,"dpf-bank1-substrate-missing",21),
            (0xB2FA83,"dpf-bank1-substrate-degraded",21),
            (0xB3F981,"dpf-bank2-substrate-missing",21),
            (0xB3FA83,"dpf-bank2-substrate-degraded",21),
        }){
            var gmMatch=ObdJ1979Mode06.FindGmCandidate((byte)(gmId>>16),(byte)((gmId>>8)&255),(byte)(gmId&255));
            Check(gmMatch is not null&&gmMatch.Key==gmKey&&gmMatch.Footnote==gmNote,"Exact GM misfire and DPF reference.");
        }
        Check(ObdJ1979Mode06.FindGmCandidate(0xA4,0xA5,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0xAA,0xA5,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0xB3,0xF8,0x17)==null&&
            ObdJ1979Mode06.FindGmCandidate(0xB2,0xF9,0x83)==null,"No extrapolation across cylinder, bank or scale.");
        foreach(var (lambdaId,lambdaKey,lambdaNote) in new (int,string,int?)[]{
            (0x051006,"wideband-slow-response",1),
            (0x05802B,"lambda-rich-to-lean-switch-count",null),
            (0x05812B,"lambda-lean-to-rich-switch-count",null),
            (0x058220,"lambda-transition-ratio",null),
            (0x05830A,"lambda-half-period-low-threshold",null),
            (0x05840A,"lambda-half-period-high-threshold",null),
            (0x058510,"lambda-half-period-rich-to-lean",null),
            (0x058610,"lambda-half-period-lean-to-rich",null),
            (0x058710,"lambda-half-period-sum",null),
            (0x058890,"lambda-transition-asymmetry",null),
            (0x058906,"wideband-slow-response",null),
            (0x058EB1,"lambda-average-slope",null),
            (0x058FB1,"lambda-positive-slope",null),
            (0x0590B1,"lambda-negative-slope",null),
            (0x059190,"lambda-delayed-rich-to-lean",null),
            (0x059290,"lambda-delayed-lean-to-rich",null),
            (0x059310,"lambda-dynamic-period",16),
            (0x059490,"lambda-dynamic-symmetry",16),
            (0x05981E,"lambda-stuck-lean-ratio",null),
            (0x05990A,"lambda-stuck-lean-voltage",null),
            (0x059A10,"lambda-stuck-lean-time",null),
            (0x059B10,"lambda-stuck-rich-time",null),
            (0x060520,"post-catalyst-fuel-cut-transition",null),
            (0x06810A,"post-catalyst-below-target-voltage",9),
            (0x06820A,"post-catalyst-above-target-voltage",null),
            (0x068610,"post-catalyst-rich-to-lean-delay",null),
            (0x068A24,"post-catalyst-open-test",null),
            (0x068B0A,"post-catalyst-rich-test",null),
            (0x068C0A,"post-catalyst-lean-test",null),
            (0x06910A,"post-catalyst-initial-rich-to-lean-delay",null),
            (0x06920A,"post-catalyst-initial-lean-to-rich-delay",null),
            (0x069303,"post-catalyst-slow-rich-to-lean",null),
            (0x069403,"post-catalyst-slow-lean-to-rich",null),
        }){
            var lambdaMatch=ObdJ1979Mode06.FindGmCandidate((byte)(lambdaId>>16),(byte)((lambdaId>>8)&255),(byte)(lambdaId&255));
            Check(lambdaMatch is not null&&lambdaMatch.Key==lambdaKey&&lambdaMatch.Footnote==lambdaNote,"Exact GM bank two lambda reference.");
        }
        Check(ObdJ1979Mode06.FindGmCandidate(0x05,0x93,0x90)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x06,0x81,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x07,0x81,0x0A)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x06,0x93,0x10)==null,"No extrapolation across sensor or scaling ID.");
        foreach(var (bankOneId,bankOneKey,bankOneNote) in new (int,string,int?)[]{
            (0x011006,"wideband-slow-response",1),
            (0x018016,"pm-temperature-plausibility",null),
            (0x01802B,"lambda-rich-to-lean-switch-count",10),
            (0x018124,"pm-temperature-performance-count",16),
            (0x01812B,"lambda-lean-to-rich-switch-count",10),
            (0x018241,"pm-shunt-current",16),
            (0x018341,"pm-regeneration-electrode-current",16),
            (0x018404,"pm-regeneration-electrode-difference",16),
            (0x01850C,"pm-protection-tube-voltage",16),
            (0x018724,"pm-sensitivity-count",16),
            (0x018941,"pm-circuit-low-current",21),
            (0x018FB1,"lambda-positive-slope",null),
            (0x0190B1,"lambda-negative-slope",null),
            (0x019190,"lambda-delayed-rich-to-lean",11),
            (0x019290,"lambda-delayed-lean-to-rich",11),
            (0x019310,"lambda-dynamic-period",16),
            (0x019490,"lambda-dynamic-symmetry",16),
            (0x019583,"pm-protection-tube-signed-performance",21),
            (0x019641,"pm-processor-current",21),
            (0x01981E,"lambda-stuck-lean-ratio",null),
            (0x01990A,"lambda-stuck-lean-voltage",null),
            (0x019A10,"lambda-stuck-lean-time",null),
            (0x019B10,"lambda-stuck-rich-time",null),
            (0x01D024,"lambda-overrun-plausibility-count",null),
            (0x01D124,"lambda-dynamic-signal-count",null),
            (0x01D210,"nox-high-to-low-time",null),
            (0x01D211,"nox-dynamic-response-time",null),
            (0x01D386,"nox-high-signal",null),
            (0x01D424,"nox-signal-debounce-count",null),
            (0x01D486,"nox-low-signal",null),
            (0x01D5AF,"nox-signal-ewma",null),
            (0x01D5B0,"nox-signal-ewma",null),
            (0x01E010,"lambda-increasing-low-time",null),
            (0x01E090,"lambda-increasing-signed-time",16),
            (0x01E110,"lambda-increasing-high-time",null),
            (0x01E210,"lambda-decreasing-low-time",null),
            (0x01E290,"lambda-decreasing-signed-time",16),
            (0x01E310,"lambda-decreasing-high-time",14),
            (0x01E320,"lambda-decreasing-high-ratio",15),
            (0x01E430,"oxygen-part-load-high",null),
            (0x01E530,"oxygen-part-load-low",null),
            (0x01E610,"nox-low-to-high-delay",15),
            (0x01E611,"nox-low-to-high-time",14),
            (0x01E720,"nox-low-to-high-ratio",null),
            (0x01E8B0,"oxygen-overrun-plausibility-percent",null),
            (0x01E824,"oxygen-overrun-plausibility-count",17),
            (0x01E9B0,"oxygen-load-plausibility-percent",null),
            (0x01E924,"oxygen-load-plausibility-count",17),
            (0x01EA24,"nox-heater-sense-count",null),
            (0x01D624,"nox-high-to-low-count",16),
            (0x01ED24,"oxygen-load-plausibility-count",17),
            (0x01EDB0,"oxygen-overrun-plausibility-percent",16),
            (0x01EE24,"oxygen-load-plausibility-count",17),
            (0x01EEB0,"oxygen-load-plausibility-percent",16),
            (0x01EF20,"nox-self-diagnostic-ratio",16),
            (0x01F010,"lambda-increasing-low-time",16),
            (0x01F090,"lambda-sensor2-increasing-signed-time",16),
            (0x01F110,"lambda-increasing-high-time",16),
            (0x01F210,"lambda-decreasing-low-time",16),
            (0x01F290,"lambda-sensor2-decreasing-signed-time",16),
            (0x01F320,"lambda-decreasing-high-ratio",16),
            (0x01F482,"nox-sensor1-min-offset",16),
            (0x01F582,"nox-sensor2-min-offset",16),
            (0x01F604,"nox-sensor2-slow-response",16),
            (0x01F782,"nox-sensor3-min-offset",16),
            (0x01F820,"nox-sensor3-self-diagnostic-ratio",16),
        }){
            var bankOneMatch=ObdJ1979Mode06.FindGmCandidate((byte)(bankOneId>>16),(byte)((bankOneId>>8)&255),(byte)(bankOneId&255));
            Check(bankOneMatch is not null&&bankOneMatch.Key==bankOneKey&&bankOneMatch.Footnote==bankOneNote,"Exact GM bank one lambda, PM and NOx reference.");
        }
        Check(ObdJ1979Mode06.FindGmCandidate(0x01,0x82,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x01,0xF4,0x83)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x01,0xE3,0x90)==null,"No extrapolation between scaling IDs.");
        foreach(var (downstreamId,downstreamKey,downstreamNote) in new (int,string,int?)[]{
            (0x01F990,"lambda-sensor3-increasing-time",16),
            (0x01FA90,"lambda-sensor3-decreasing-time",16),
            (0x01FB24,"oxygen-sensor3-overrun-count",17),
            (0x01FBB0,"oxygen-sensor3-overrun-percent",16),
            (0x01FC24,"oxygen-sensor3-load-count",17),
            (0x01FCB0,"oxygen-sensor3-load-percent",16),
            (0x020520,"post-catalyst-fuel-cut-transition",null),
            (0x028016,"pm-temperature-plausibility",16),
            (0x028124,"pm-temperature-performance-count",16),
            (0x02810A,"lambda-functional-max-voltage",8),
            (0x028241,"pm-shunt-current",16),
            (0x02820A,"lambda-functional-min-voltage",8),
            (0x028341,"pm-regeneration-electrode-current",16),
            (0x028404,"pm-regeneration-electrode-difference",16),
            (0x02850C,"pm-protection-tube-voltage",16),
            (0x028610,"post-catalyst-rich-to-lean-delay",null),
            (0x028635,"post-catalyst-rich-to-lean-delay",null),
            (0x028724,"pm-sensitivity-count",16),
            (0x028941,"pm-circuit-low-current",21),
            (0x028A24,"post-catalyst-open-test",null),
            (0x028B0A,"post-catalyst-rich-test",null),
            (0x028C0A,"post-catalyst-lean-test",null),
            (0x02910A,"post-catalyst-initial-rich-to-lean-delay",null),
            (0x02920A,"post-catalyst-initial-lean-to-rich-delay",null),
            (0x029303,"post-catalyst-slow-rich-to-lean",null),
            (0x029311,"post-catalyst-rich-to-lean-gradient-time",16),
            (0x029403,"post-catalyst-slow-lean-to-rich",null),
            (0x029583,"pm-protection-tube-signed-performance",21),
            (0x029641,"pm-processor-current",21),
            (0x02D024,"lambda-overrun-plausibility-count",16),
            (0x02D030,"lambda-overrun-plausibility-percent",16),
            (0x02D124,"lambda-dynamic-signal-count",16),
            (0x02D210,"nox-high-to-low-time",16),
            (0x02D424,"nox-signal-debounce-count",16),
            (0x02D501,"nox-insufficient-peak",null),
            (0x02D5AF,"nox-signal-ewma",null),
            (0x02D5B0,"nox-signal-ewma",16),
            (0x02D601,"nox-performance",14),
            (0x02D730,"oxygen-part-load-high",null),
            (0x02D830,"oxygen-part-load-low",null),
            (0x02E010,"lambda-increasing-low-time",16),
            (0x02E020,"nox-self-diagnostic-ratio",15),
            (0x02E081,"nox-self-diagnostic-signed",14),
            (0x02E090,"lambda-sensor1-increasing-signed-time",16),
            (0x02E0AF,"nox-self-diagnostic-signed",16),
            (0x02E110,"lambda-increasing-high-time",16),
            (0x02E181,"nox-stuck-in-range",null),
            (0x02E1AF,"nox-stuck-in-range",16),
            (0x02E210,"lambda-decreasing-low-time",16),
            (0x02E281,"nox-self-diagnostic-abort",null),
            (0x02E290,"lambda-sensor1-decreasing-signed-time",16),
            (0x02E320,"lambda-decreasing-high-ratio",16),
            (0x02E610,"nox-low-to-high-delay",16),
            (0x02E720,"nox-low-to-high-ratio",16),
            (0x02E824,"oxygen-overrun-plausibility-count",17),
            (0x02E8B0,"oxygen-overrun-plausibility-percent",null),
            (0x02E924,"oxygen-load-plausibility-count",17),
            (0x02E9B0,"oxygen-load-plausibility-percent",null),
            (0x02EA24,"nox-heater-sense-count",null),
            (0x02ED24,"oxygen-overrun-plausibility-count",17),
            (0x02EDB0,"oxygen-overrun-plausibility-percent",16),
            (0x02EE24,"oxygen-load-plausibility-count",17),
            (0x02EEB0,"oxygen-load-plausibility-percent",16),
            (0x02EF20,"nox-self-diagnostic-ratio",16),
            (0x02F010,"lambda-increasing-low-time",null),
            (0x02F090,"lambda-increasing-signed-time",16),
            (0x02F110,"lambda-increasing-high-time",null),
            (0x02F210,"lambda-decreasing-low-time",null),
            (0x02F290,"lambda-decreasing-signed-time",16),
            (0x02F320,"lambda-decreasing-high-ratio",null),
            (0x02F482,"nox-sensor1-min-offset",16),
            (0x02F582,"nox-sensor2-min-offset",16),
            (0x02F604,"nox-sensor2-slow-response",16),
            (0x02F782,"nox-sensor3-min-offset",16),
            (0x02F820,"nox-sensor3-self-diagnostic-ratio",16),
            (0x02F990,"lambda-sensor3-increasing-time",16),
            (0x02FA90,"lambda-sensor3-decreasing-time",16),
            (0x02FB24,"oxygen-sensor3-overrun-count",17),
            (0x02FBB0,"oxygen-sensor3-overrun-percent",16),
            (0x02FC24,"oxygen-sensor3-load-count",17),
            (0x02FCB0,"oxygen-sensor3-load-percent",16),
        }){
            var downstreamMatch=ObdJ1979Mode06.FindGmCandidate((byte)(downstreamId>>16),(byte)((downstreamId>>8)&255),(byte)(downstreamId&255));
            Check(downstreamMatch is not null&&downstreamMatch.Key==downstreamKey&&downstreamMatch.Footnote==downstreamNote,"Exact GM downstream and sensor three reference.");
        }
        Check(ObdJ1979Mode06.FindGmCandidate(0x02,0x86,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x02,0xE0,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x01,0xFC,0x81)==null,"No extrapolation between scaling IDs.");
        foreach(var (additionalId,additionalKey,additionalNote) in new (int,string,int?)[]{
            (0x038016,"pm-temperature-plausibility",null),
            (0x038124,"pm-temperature-performance-count",null),
            (0x038241,"pm-shunt-current",null),
            (0x038341,"pm-regeneration-electrode-current",null),
            (0x038404,"pm-regeneration-electrode-difference",null),
            (0x03850C,"pm-protection-tube-voltage",null),
            (0x038724,"pm-sensitivity-count",null),
            (0x038941,"pm-circuit-low-current",21),
            (0x038A24,"post-catalyst-open-test",null),
            (0x038B0A,"post-catalyst-rich-test",null),
            (0x038C0A,"post-catalyst-lean-test",null),
            (0x03910A,"post-catalyst-initial-rich-to-lean-delay",null),
            (0x03920A,"post-catalyst-initial-lean-to-rich-delay",null),
            (0x039303,"post-catalyst-slow-rich-to-lean",null),
            (0x039403,"post-catalyst-slow-lean-to-rich",null),
            (0x039583,"pm-protection-tube-signed-performance",21),
            (0x039641,"pm-processor-current",21),
            (0x03D024,"lambda-overrun-plausibility-count",16),
            (0x03D124,"lambda-dynamic-signal-count",16),
            (0x03D210,"nox-high-to-low-time",16),
            (0x03D424,"nox-signal-debounce-count",16),
            (0x03D5AF,"nox-signal-ewma",16),
            (0x03D5B0,"nox-signal-ewma",16),
            (0x03D601,"nox-performance",16),
            (0x03D624,"nox-high-to-low-count",16),
            (0x03E090,"lambda-sensor1-increasing-signed-time",16),
            (0x03E010,"lambda-increasing-low-time",16),
            (0x03E0AF,"nox-self-diagnostic-signed",16),
            (0x03E110,"lambda-increasing-high-time",16),
            (0x03E210,"lambda-decreasing-low-time",16),
            (0x03E281,"nox-self-diagnostic-abort",16),
            (0x03E290,"lambda-sensor1-decreasing-signed-time",16),
            (0x03E320,"lambda-decreasing-high-ratio",16),
            (0x03E610,"nox-low-to-high-delay",16),
            (0x03E720,"nox-low-to-high-ratio",16),
            (0x03E824,"oxygen-overrun-plausibility-count",17),
            (0x03E8B0,"oxygen-overrun-plausibility-percent",16),
            (0x03E924,"oxygen-load-plausibility-count",17),
            (0x03E9B0,"oxygen-load-plausibility-percent",16),
            (0x03ED24,"oxygen-overrun-plausibility-count",17),
            (0x03EDB0,"oxygen-overrun-plausibility-percent",16),
            (0x03EE24,"oxygen-load-plausibility-count",17),
            (0x03EEB0,"oxygen-load-plausibility-percent",16),
            (0x03EF20,"nox-self-diagnostic-ratio",16),
            (0x03F010,"lambda-increasing-low-time",16),
            (0x03F090,"lambda-sensor2-increasing-signed-time",16),
            (0x03F110,"lambda-increasing-high-time",16),
            (0x03F210,"lambda-decreasing-low-time",16),
            (0x03F290,"lambda-sensor2-decreasing-signed-time",16),
            (0x03F320,"lambda-decreasing-high-ratio",16),
            (0x03F482,"nox-sensor1-min-offset",16),
            (0x03F582,"nox-sensor2-min-offset",16),
            (0x03F604,"nox-sensor2-slow-response",16),
            (0x03F782,"nox-sensor3-min-offset",16),
            (0x03F820,"nox-sensor3-self-diagnostic-ratio",16),
            (0x03F92F,"pm-sensitivity-percent",16),
            (0x03F990,"lambda-sensor3-increasing-time",16),
            (0x03FA90,"lambda-sensor3-decreasing-time",16),
            (0x03FB24,"oxygen-sensor3-overrun-count",17),
            (0x03FBB0,"oxygen-sensor3-overrun-percent",16),
            (0x03FC24,"oxygen-sensor3-load-count",17),
            (0x03FCB0,"oxygen-sensor3-load-percent",16),
            (0x03FD41,"pm-shunt-current",16),
            (0x03FE2F,"pm-protection-tube-integrated-voltage-percent",16),
            (0x048016,"pm-temperature-plausibility",16),
            (0x048124,"pm-temperature-performance-count",16),
            (0x048241,"pm-shunt-current",16),
            (0x048341,"pm-regeneration-electrode-current",16),
            (0x048404,"pm-regeneration-electrode-difference",16),
            (0x04850C,"pm-protection-tube-voltage",16),
            (0x048941,"pm-circuit-low-current",21),
            (0x048724,"pm-sensitivity-count",16),
            (0x049583,"pm-protection-tube-signed-performance",21),
            (0x049641,"pm-processor-current",21),
            (0x04D024,"lambda-overrun-plausibility-count",16),
            (0x04D124,"lambda-dynamic-signal-count",16),
            (0x04D210,"nox-high-to-low-time",16),
            (0x04D424,"nox-signal-debounce-count",16),
            (0x04D5AF,"nox-signal-ewma",16),
            (0x04D5B0,"nox-signal-ewma",16),
            (0x04D624,"nox-high-to-low-count",16),
            (0x04E010,"lambda-increasing-low-time",16),
            (0x04E090,"lambda-sensor1-increasing-signed-time",16),
            (0x04E110,"lambda-increasing-high-time",16),
            (0x04E210,"lambda-decreasing-low-time",16),
            (0x04E290,"lambda-sensor1-decreasing-signed-time",16),
            (0x04E320,"lambda-decreasing-high-ratio",16),
            (0x04E610,"nox-low-to-high-delay",16),
            (0x04E720,"nox-low-to-high-ratio",16),
            (0x04E824,"oxygen-overrun-plausibility-count",17),
            (0x04E8B0,"oxygen-overrun-plausibility-percent",16),
            (0x04E924,"oxygen-load-plausibility-count",17),
            (0x04E9B0,"oxygen-load-plausibility-percent",16),
            (0x04ED24,"oxygen-overrun-plausibility-count",17),
            (0x04EDB0,"oxygen-overrun-plausibility-percent",16),
            (0x04EE24,"oxygen-load-plausibility-count",17),
            (0x04EEB0,"oxygen-load-plausibility-percent",16),
            (0x04EF20,"nox-self-diagnostic-ratio",16),
            (0x04F010,"lambda-increasing-low-time",16),
            (0x04F090,"lambda-sensor2-increasing-signed-time",16),
            (0x04F110,"lambda-increasing-high-time",16),
            (0x04F210,"lambda-decreasing-low-time",16),
            (0x04F290,"lambda-sensor2-decreasing-signed-time",16),
            (0x04F320,"lambda-decreasing-high-ratio",16),
            (0x04F482,"nox-sensor1-min-offset",16),
            (0x04F582,"nox-sensor2-min-offset",16),
            (0x04F604,"nox-sensor2-slow-response",16),
            (0x04F782,"nox-sensor3-min-offset",16),
            (0x04F820,"nox-sensor3-self-diagnostic-ratio",16),
            (0x04F990,"lambda-sensor3-increasing-time",16),
            (0x04FA90,"lambda-sensor3-decreasing-time",16),
            (0x04FB24,"oxygen-sensor4-overrun-count",17),
            (0x04FBB0,"oxygen-sensor3-overrun-percent",16),
            (0x04FC24,"oxygen-sensor4-load-count",17),
            (0x04FCB0,"oxygen-sensor3-load-percent",16),
            (0x078A24,"post-catalyst-open-test",null),
            (0x078B0A,"post-catalyst-rich-test",null),
            (0x078C0A,"post-catalyst-lean-test",null),
            (0x07910A,"post-catalyst-initial-rich-to-lean-delay",null),
            (0x07920A,"post-catalyst-initial-lean-to-rich-delay",null),
            (0x079303,"post-catalyst-slow-rich-to-lean",null),
            (0x079403,"post-catalyst-slow-lean-to-rich",null),
            (0x21A206,"oxidation-catalyst-passive-efficiency",null),
            (0x21A239,"oxidation-catalyst-passive-efficiency",16),
            (0x21A384,"main-catalyst-efficiency",16),
            (0x21A484,"pre-catalyst-efficiency",16),
            (0x21A511,"doc2-dpf-regeneration-efficiency",16),
            (0x21A684,"nox-no2-feed-gas-monitor",18),
            (0x21A783,"catalyst-system-low-efficiency",20),
            (0x31A02F,"egr-slow-increasing-flow",15),
            (0x31A082,"egr-slow-increasing-flow",14),
            (0x31A12F,"egr-slow-decreasing-flow",15),
            (0x31A182,"egr-slow-decreasing-flow",14),
            (0x31A205,"egr-cooler-efficiency",16),
            (0x31A206,"egr-cooler-efficiency",null),
            (0x31A382,"egr-excessive-flow",null),
            (0x31A482,"egr-insufficient-flow",null),
            (0x31A52F,"egr-b-slow-increasing-flow",16),
            (0x31A62F,"egr-b-slow-decreasing-flow",16),
            (0x31A705,"egr-low-pressure-cooler-efficiency",null),
            (0x31A8FD,"egrf-deceleration-service-test",null),
            (0x31A9FD,"egrf-quick-test",6),
            (0x31AA24,"oxygen-positive-rationality-count",null),
            (0x31AB24,"oxygen-negative-rationality-count",null),
            (0x31AC24,"throttle-airflow-positive-deviation",null),
            (0x31AD24,"throttle-airflow-negative-deviation",null),
            (0x31B024,"egr-low-pressure-insufficient-flow",17),
            (0x31B182,"egr-high-pressure-model-insufficient-flow",19),
            (0x31B282,"egr-low-pressure-model-insufficient-flow",19),
            (0x31B382,"egr-high-pressure-model-excessive-flow",19),
            (0x31B482,"egr-low-pressure-model-excessive-flow",19),
            (0x35B2AF,"vvlr-oil-valve1-stuck-high",16),
            (0x35B3AF,"vvlr-oil-valve1-stuck-low",16),
            (0x35B4AF,"vvlr-oil-valve2-stuck-high",16),
            (0x35B5AF,"vvlr-oil-valve2-stuck-low",16),
            (0x35C024,"sliding-cam-a-actuator-a-profile-performance",16),
            (0x35C124,"sliding-cam-a-actuator-b-profile-performance",16),
            (0x35C224,"sliding-cam-a-actuator-c-profile-performance",16),
            (0x35C324,"sliding-cam-a-actuator-d-profile-performance",16),
            (0x35C424,"sliding-cam-a-actuator-e-profile-performance",16),
            (0x35C524,"sliding-cam-a-actuator-f-profile-performance",16),
            (0x35C624,"sliding-cam-a-actuator-g-profile-performance",16),
            (0x35C724,"sliding-cam-a-actuator-h-profile-performance",16),
            (0x35CA24,"sliding-cam-a-position-sensor-a-performance",16),
            (0x35CB24,"sliding-cam-a-position-sensor-b-performance",16),
            (0x35CC24,"sliding-cam-a-position-sensor-c-performance",16),
            (0x35CD24,"sliding-cam-a-position-sensor-d-performance",16),
            (0x35CE24,"sliding-cam-a-position-sensor-e-performance",16),
            (0x35CF24,"sliding-cam-a-position-sensor-f-performance",16),
            (0x35D024,"sliding-cam-a-sleeve-sensor-a-performance",16),
            (0x35D124,"sliding-cam-a-sleeve-sensor-b-performance",16),
            (0x35D224,"sliding-cam-a-actuator-a-pin-stuck",16),
            (0x35D324,"sliding-cam-a-actuator-b-pin-stuck",16),
            (0x35D424,"sliding-cam-a-actuator-c-pin-stuck",16),
            (0x35D524,"sliding-cam-a-actuator-d-pin-stuck",16),
            (0x35D624,"sliding-cam-a-actuator-e-pin-stuck",16),
            (0x35D724,"sliding-cam-a-actuator-f-pin-stuck",16),
            (0x35D824,"sliding-cam-a-actuator-g-pin-stuck",16),
            (0x35D924,"sliding-cam-a-actuator-h-pin-stuck",16),
            (0x35DA24,"sliding-cam-a-sleeve-sensor-a-unintended-shift",16),
            (0x35DB24,"sliding-cam-a-sleeve-sensor-b-unintended-shift",16),
            (0x36C024,"sliding-cam-b-actuator-a-profile-performance",16),
            (0x36C124,"sliding-cam-b-actuator-b-profile-performance",16),
            (0x36C224,"sliding-cam-b-actuator-c-profile-performance",16),
            (0x36C324,"sliding-cam-b-actuator-d-profile-performance",16),
            (0x36C424,"sliding-cam-b-sleeve-sensor-a-performance",16),
            (0x36C524,"sliding-cam-b-sleeve-sensor-b-performance",16),
            (0x36C624,"sliding-cam-b-actuator-a-pin-stuck",16),
            (0x36C724,"sliding-cam-b-actuator-b-pin-stuck",16),
            (0x36C824,"sliding-cam-b-actuator-c-pin-stuck",16),
            (0x36C924,"sliding-cam-b-actuator-d-pin-stuck",16),
            (0x36CA24,"sliding-cam-b-sleeve-sensor-a-unintended-shift",16),
            (0x36CB24,"sliding-cam-b-sleeve-sensor-b-unintended-shift",16),
            (0x3AEC0A,"evap-large-leak-erev-test1",null),
            (0x3AED0A,"evap-large-leak-erev-test2",null),
            (0x3AEEFD,"evap-large-leak-erev-test3",null),
            (0x3CC332,"evap-small-leak-diameter",null),
            (0x3CC3B0,"evap-small-leak-slope",null),
            (0x3CC805,"evap-natural-vacuum-small-leak",null),
            (0x3CC820,"evap-natural-vacuum-small-leak",null),
            (0x3CC8FD,"evap-natural-vacuum-small-leak",null),
            (0x3CC920,"evap-natural-vacuum-rezero",null),
            (0x3CC9FE,"evap-canister-vent-valve-stuck-closed",null),
            (0x3CCA24,"evap-fuel-level-plausibility",null),
            (0x3CCB24,"evap-natural-vacuum-plausibility",null),
            (0x3CCBFE,"evap-canister-purge-valve-stuck-open",null),
            (0x3CE5FE,"evap-vent-valve-stuck-open-pressure",null),
            (0x3CE62E,"evap-vent-valve-stuck-closed-boolean",null),
            (0x3CE7FE,"evap-vent-valve-stuck-closed-pressure",null),
            (0x3CE8FD,"evap-vent-valve-stuck-closed-kpa",null),
            (0x3CE9FD,"evap-pump-tank-restriction-pressure",16),
            (0x41EA24,"nox-heater-sense-sensor1",null),
            (0x41EC24,"nox-heater-sense-sensor1",16),
            (0x41ED24,"nox-heater-sense-sensor3",21),
            (0x42EA24,"nox-heater-sense-sensor2",null),
            (0x42EC24,"nox-heater-sense-sensor2",16),
            (0x42ED24,"nox-heater-sense-sensor3",21),
            (0x43D011,"heater-activation-duration",null),
            (0x43D10F,"heater-current-feedback",null),
            (0x43D224,"heater-feedback-sample-count",null),
            (0x43D384,"heater-resistance-deviation",null),
            (0x43EA24,"nox-heater-sense-sensor3",16),
            (0x43EC24,"nox-heater-sense-sensor3",16),
            (0x43ED24,"nox-heater-sense-sensor3",21),
            (0x44EA24,"nox-heater-sense-sensor4",16),
            (0x44EC24,"nox-heater-sense-sensor4",16),
        }){
            var additionalMatch=ObdJ1979Mode06.FindGmCandidate((byte)(additionalId>>16),(byte)((additionalId>>8)&255),(byte)(additionalId&255));
            Check(additionalMatch is not null&&additionalMatch.Key==additionalKey&&additionalMatch.Footnote==additionalNote,"Exact GM additional sensor reference.");
        }
        Check(ObdJ1979Mode06.FindGmCandidate(0x04,0xF9,0x2F)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x03,0xFC,0x81)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x04,0xE2,0x81)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x31,0xAF,0x23)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x07,0x8B,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x22,0xA7,0x83)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x36,0xCC,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x35,0xB2,0xB0)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x3C,0xE9,0x2E)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x44,0xED,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x45,0xEA,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0x43,0xD3,0x13)==null&&
            ObdJ1979Mode06.FindGmCandidate(0xAA,0x0B,0x23)==null&&
            ObdJ1979Mode06.FindGmCandidate(0xAE,0x0C,0x24)==null&&
            ObdJ1979Mode06.FindGmCandidate(0xAA,0xA5,0x24)==null,"No extrapolation between sensors or scaling IDs.");
        Check(ObdJ1979Mode06.DecodeGmReferenceScale(0x81,0xA1,0x8F,65535,32768,32767)
            is {Unit:"us",Value:-1,Minimum:-32768,Maximum:32767,Definition:ObdJ1979Mode06.GmMode06Reference}&&
            ObdJ1979Mode06.DecodeGmReferenceScale(0x81,0xF1,0xFB,65535,32768,32767)
            is {Unit:"kPa",Value:-10,Minimum:-327680,Maximum:327670}&&
            ObdJ1979Mode06.DecodeGmReferenceScale(0x82,0xA1,0x8F,65535,32768,32767)==null&&
            ObdJ1979Mode06.DecodeGmReferenceScale(0x81,0xF2,0xFB,65535,32768,32767)==null,
            "Scoped GM timing and rail pressure arithmetic");

        foreach(byte mid in new byte[]{0x41,0x42,0x43,0x45,0x46,0x47}){
            var resistance=ObdJ1979Mode06.DecodeGmReferenceScale(mid,0xD3,0x84,65535,32768,32767);
            Check(resistance is {Unit:"ohm",Definition:ObdJ1979Mode06.GmMode06Reference}&&
                Math.Abs(resistance.Value+0.001)<1e-12&&Math.Abs(resistance.Minimum+32.768)<1e-12&&
                Math.Abs(resistance.Maximum-32.767)<1e-12,"GM differential heater resistance");
        }
        Check(ObdJ1979Mode06.DecodeGmReferenceScale(0x44,0xD3,0x84,0,0,1)==null&&
            ObdJ1979Mode06.DecodeGmReferenceScale(0x81,0xB1,0x84,0,0,1)==null&&
            ObdJ1979Mode06.DecodeGmReferenceScale(0x44,0xD3,0x13,0,0,1)==null,
            "No GM heater unit extrapolation to other triples");
        foreach(byte mid in new byte[]{1,2,3,4})
        foreach(byte tid in new byte[]{0xF4,0xF5,0xF7}){
            var ppm=ObdJ1979Mode06.DecodeGmReferenceScale(mid,tid,0x82,65535,32768,32767);
            Check(ppm is {Unit:"ppm",Definition:ObdJ1979Mode06.GmMode06Reference}&&
                Math.Abs(ppm.Value+0.1)<1e-12&&Math.Abs(ppm.Minimum+3276.8)<1e-9&&
                Math.Abs(ppm.Maximum-3276.7)<1e-9,"GM NOx ppm exact reference");
        }
        foreach(var (mid,tid,factor,unit) in new (byte,byte,double,string)[]{
            (1,0xD5,0.003052,"%"),(2,0xD5,1,"%"),(3,0xD5,1,"%"),(4,0xD5,1,"%"),
            (2,0xE1,1,"%"),(2,0xE0,1,"1"),(3,0xE0,1,"1")}){
            var nox=ObdJ1979Mode06.DecodeGmReferenceScale(mid,tid,0xAF,65535,32768,32767);
            Check(nox is not null&&nox.Unit==unit&&Math.Abs(nox.Value+factor)<1e-12&&
                Math.Abs(nox.Minimum+32768*factor)<1e-9&&Math.Abs(nox.Maximum-32767*factor)<1e-9,
                "GM NOx AF exact reference");
        }
        Check(ObdJ1979Mode06.DecodeGmReferenceScale(0x35,0xB2,0xAF,0,0,1)==null&&
            ObdJ1979Mode06.DecodeGmReferenceScale(0x31,0xA0,0x82,0,0,1)==null&&
            ObdJ1979Mode06.DecodeGmReferenceScale(4,0xE0,0xAF,0,0,1)==null&&
            ObdJ1979Mode06.DecodeGmReferenceScale(5,0xF4,0x82,0,0,1)==null,
            "No GM NOx projection extrapolation");
        var noxConsole=ObdJ1979Interpretation.Interpret([6,2],
            Convert.FromHexString("4602F482FFFF80007FFF")).Description;
        Check(noxConsole.Contains("GM_UNIT=ppm")&&noxConsole.Contains("GM_APPLICABILITY=UNVERIFIED"),
            "GM NOx ppm console evidence");
        var heaterConsole=ObdJ1979Interpretation.Interpret([6,0x43],
            Convert.FromHexString("4643D384FFFF80007FFF")).Description;
        Check(heaterConsole.Contains("GM_UNIT=ohm")&&heaterConsole.Contains("GM_APPLICABILITY=UNVERIFIED"),
            "GM heater resistance console evidence");
        var gmConsole=ObdJ1979Interpretation.Interpret([6,0x81],
            Convert.FromHexString("4681A18FFFFF80007FFF")).Description;
        Check(gmConsole.Contains("GM_CANDIDATE=cylinder1-injection-advance-time")&&
            gmConsole.Contains("GM_REFERENCE=GM-GMLAN-MODE06-REV4")&&
            gmConsole.Contains("GM_FOOTNOTE=15")&&gmConsole.Contains("GM_APPLICABILITY=UNVERIFIED")&&
            gmConsole.Contains("GM_VALUE=-1")&&gmConsole.Contains("GM_UNIT=us"),"GM timing console evidence");
        var unknownConsole=ObdJ1979Interpretation.Interpret([6,0x82],
            Convert.FromHexString("4682A18FFFFF80007FFF")).Description;
        Check(!unknownConsole.Contains("GM_CANDIDATE=")&&!unknownConsole.Contains("GM_VALUE="),
            "No manufacturer interpretation for an unknown triple");
        var modernConsole=ObdJ1979Interpretation.Interpret([6,1],
            Convert.FromHexString("4601033A000200010003")).Description;
        Check(modernConsole.Contains("definition=SAE-J1979DA:2011-ANNEX-E-ADDITIONS")&&
            modernConsole.Contains("unit=g"),"2011 scaling reference in console");

        // Windows uses the same four-argument command as Linux. No adapter is opened.
        {
        var folder=Directory.CreateTempSubdirectory("camarodiag-mode06-");
        try
        {
            string jsonPath=Path.Combine(folder.FullName,"availability.json");
            Check(ObdJ1979Mode06AvailabilityCli.Run(
                [ObdJ1979Mode06AvailabilityCli.Command,"0600","460080000001",jsonPath])==0,
                "Mode 06 offline report exported");
            using(var document=System.Text.Json.JsonDocument.Parse(File.ReadAllBytes(jsonPath)))
            {
                var json=document.RootElement;
                Check(json.GetProperty("schema").GetString()=="camarodiag-j1979-mode06-availability-v1"&&
                    json.GetProperty("request_hex").GetString()=="0600"&&
                    json.GetProperty("response_hex").GetString()=="460080000001"&&
                    json.GetProperty("monitor_ids").EnumerateArray().Select(x=>x.GetInt32()).SequenceEqual([1,32])&&
                    json.GetProperty("next_page_advertised").GetBoolean()&&
                    !json.GetProperty("physical_vehicle_verified").GetBoolean()&&
                    json.GetProperty("monitor_verdict").ValueKind==System.Text.Json.JsonValueKind.Null,
                    "Mode 06 cross-platform report fields and provenance bounds");
            }
            Check(ObdJ1979Mode06AvailabilityCli.Run(
                [ObdJ1979Mode06AvailabilityCli.Command,"0600","460080000001",jsonPath])==2,
                "Existing report is never overwritten");
            foreach(var invalid in new[]{new[]{"0600","462080000001"},
                new[]{"06E0","46E000000001"},new[]{"0621","462180000001"},
                new[]{"060","460080000001"},new[]{"0600","46008000000G"}})
            {
                string candidate=Path.Combine(folder.FullName,Guid.NewGuid().ToString("N")+".json");
                Check(ObdJ1979Mode06AvailabilityCli.Run(
                    [ObdJ1979Mode06AvailabilityCli.Command,invalid[0],invalid[1],candidate])==2&&
                    !File.Exists(candidate),"Wrong echo, overflow, test MID, truncated and bad hex rejected");
            }
            Check(ObdJ1979Mode06AvailabilityCli.Run(
                [ObdJ1979Mode06AvailabilityCli.Command,"0600","460080000001",
                    Path.Combine(folder.FullName,"mixed.json"),"--j2534"])==2,
                "Mixed active diagnostic flags rejected before opening a driver");
        }
        finally
        {
            folder.Delete(recursive:true);
        }
        }

        {
        var folder=Directory.CreateTempSubdirectory("camarodiag-mode06-tests-");
        try
        {
            string path=Path.Combine(folder.FullName,"tests.json");
            string raw="462180240064000000C82181240065000000C8";
            Check(ObdJ1979Mode06AvailabilityCli.Run(
                [ObdJ1979Mode06AvailabilityCli.TestsCommand,"0621",raw,path])==0,
                "Mode 06 multiple test values exported by offline bridge");
            using(var report=System.Text.Json.JsonDocument.Parse(File.ReadAllBytes(path)))
            {
                var root=report.RootElement;
                Check(root.GetProperty("schema").GetString()=="camarodiag-j1979-mode06-tests-v1"&&
                    root.GetProperty("record_count").GetInt32()==2&&
                    root.GetProperty("records")[0].GetProperty("scaled").GetProperty("unit").GetString()=="count"&&
                    root.GetProperty("records")[0].GetProperty("scaled").GetProperty("value").GetDouble()==100d&&
                    root.GetProperty("records")[1].GetProperty("value_encoded").GetInt32()==101&&
                    root.GetProperty("records")[0].GetProperty("scaled").GetProperty("monitor_verdict").ValueKind==
                        System.Text.Json.JsonValueKind.Null&&
                    root.GetProperty("ecu_attribution_verified").GetBoolean()==false,
                    "Mode 06 raw fields, scaling and absence of physical or diagnostic verdict");
            }
            foreach(var invalid in new[]{
                new[]{"0620",raw},new[]{"0621",raw[..^2]},
                new[]{"0621","462280240064000000C8"},
                new[]{"0621","462180240064000000C8G0"},
                new[]{"0621",raw+"00"}})
            {
                string rejectedPath=Path.Combine(folder.FullName,Guid.NewGuid().ToString("N")+".json");
                Check(ObdJ1979Mode06AvailabilityCli.Run(
                    [ObdJ1979Mode06AvailabilityCli.TestsCommand,invalid[0],invalid[1],rejectedPath])==2&&
                    !File.Exists(rejectedPath),"Mode 06 wrong MID or malformed bounded tests rejected");
            }
        }
        finally
        {
            folder.Delete(recursive:true);
        }
        }
        var availability = ObdJ1979Mode06.DecodeAvailability(
            [0x06, 0x00], [0x46, 0x00, 0x80, 0, 0, 0x01]);
        Check(availability.BaseId == 0 &&
            availability.MonitorIds.SequenceEqual(new byte[] { 1, 0x20 }) &&
            availability.HasNextPage, "MID bitmap and continuation bit.");
        Reject<NotSupportedException>(() =>
            ((IList<byte>)availability.MonitorIds)[0] = 0x7F,
            "Decoded Mode 06 MID bitmap is immutable.");
        var last = ObdJ1979Mode06.DecodeAvailability(
            [0x06, 0xE0], [0x46, 0xE0, 0x80, 0, 0, 0]);
        Check(last.MonitorIds.SequenceEqual(new byte[] { 0xE1 }) &&
            !last.HasNextPage, "Terminal MID page does not wrap.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Mode06.DecodeAvailability(
                [0x06, 0xE0], [0x46, 0xE0, 0, 0, 0, 1]),
            "MID beyond FF is not silently wrapped.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Mode06.DecodeAvailability(
                [0x06, 0x20], [0x46, 0x00, 0x80, 0, 0, 0]),
            "Wrong echoed availability MID rejected.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Mode06.DecodeAvailability(
                [0x06, 0x00], [0x46, 0x00, 0, 0, 0]),
            "Truncated monitor availability rejected.");

        var records = ObdJ1979Mode06.DecodeTests([0x06, 0x21],
            [0x46, 0x21, 0x80, 0x24, 0x00, 0x64, 0x00, 0, 0x00, 0xC8,
                   0x21, 0x81, 0x24, 0x00, 0x65, 0x00, 0, 0x00, 0xC8]);
        Check(records.Count == 2 &&
            records[0] is { MonitorId: 0x21, TestId: 0x80, UnitScalingId: 0x24,
                Value: 100, Minimum: 0, Maximum: 200 } &&
            records[1] is { TestId: 0x81, Value: 101 },
            "Two nine-byte test records are decoded without assumed scaling.");
        Reject<NotSupportedException>(() =>
            ((IList<ObdJ1979Mode06.Test>)records).Clear(),
            "Decoded Mode 06 test records cannot be erased by a caller.");
        Check(records.Count == 2, "Mode 06 test records survive mutation attempt.");
        // A 4095-byte classic ISO-TP envelope admits at most 454 complete
        // Mode 06 records: one service byte plus nine bytes per record.
        static byte[] MonitorPayload(int count)
        {
            var payload = new byte[1 + 9 * count];
            payload[0] = 0x46;
            for (var offset = 1; offset < payload.Length; offset += 9)
            {
                payload[offset] = 0x21;
                payload[offset + 1] = 0x80;
                payload[offset + 2] = 0x24;
            }
            return payload;
        }
        var repeat=Convert.FromHexString("462180240064000000C82180240064000000C8");
        var conflict=Convert.FromHexString("462180240064000000C82180240032000000C8");
        var distinctScale=Convert.FromHexString("462180240064000000C82180FF0032000000C8");
        Check(ObdJ1979Mode06.DecodeSelectedTests([6,0x21],repeat).Count==2&&
            ObdJ1979Mode06.DecodeSelectedTests([6,0x21],distinctScale).Count==2&&
            ObdJ1979Mode06.DecodeTests([6,0x21],conflict).Count==2,
            "Selected evidence preserves repeats, distinct units and raw decoder contract.");
        Reject<InvalidDataException>(()=>ObdJ1979Mode06.DecodeSelectedTests([6,0x21],conflict),
            "Selected ECU contradictory measurements are rejected.");
        var maximumPayload = MonitorPayload(454);
        var oversizedPayload = MonitorPayload(455);
        Check(maximumPayload.Length == 4087 &&
            ObdJ1979Mode06.DecodeTests([6,0x21],maximumPayload).Count == 454,
            "Largest complete classic Mode 06 PDU is accepted.");
        Check(oversizedPayload.Length == 4096,
            "Next complete Mode 06 record crosses the ISO-TP bound.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Mode06.DecodeTests([6,0x21],oversizedPayload),
            "Oversized complete Mode 06 PDU is rejected by the direct decoder.");
        Check(ObdJ1979Mode06.Project("0621",Convert.ToHexString(oversizedPayload),"PASSED").Count == 0,
            "Oversized Mode 06 PDU produces no partial engineering evidence.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Mode06.DecodeTests([0x06, 0x21],
                [0x46, 0x22, 0x80, 0x24, 0x00, 0x64, 0, 0, 0, 0xC8]),
            "Wrong MID in Mode 06 test is rejected.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Mode06.DecodeTests([0x06, 0x21],
                [0x46, 0x21, 0x80, 0x24, 0x00, 0x64, 0, 0, 0]),
            "Truncated monitor test record rejected.");
        Reject<ArgumentException>(() =>
            ObdJ1979Mode06.DecodeTests([0x06, 0x20],
                [0x46, 0x20, 0x80, 0x24, 0, 0, 0, 0, 0, 0]),
            "Availability MID is not decoded as test record.");
        Check(records[0].Scaled is { Unit: "count", Value: 100,
            Minimum: 0, Maximum: 200, NumericRelation: "WITHIN" },
            "Known count scale is decoded independently from monitor verdict.");
        Check(ObdJ1979Mode06.DecodeScale(0x90, 0xFFFF, 0x8000, 0x0000)
            is { Unit: "ms", Value: -1, Minimum: -32768, Maximum: 0, NumericRelation: "WITHIN" },
            "Signed monitor values and signed limits are interpreted as two's complement.");
        Check(ObdJ1979Mode06.DecodeScale(0x24, 2, 3, 1)?.NumericRelation=="INVERTED_LIMITS",
            "Inverted limits have no in-range comparison.");
        Check(ObdJ1979Mode06.DecodeScale(0xFF, 1, 0, 2) is null,
            "Unknown scaling remains raw.");
        Check(Math.Abs(ObdJ1979Mode06.DecodeScale(0x0A, 1000, 0, 2000)!.Value - 122d)<1e-10,
            "Voltage scale converts encoded counts into mV.");
        Check(ObdJ1979Interpretation.Interpret([6,0x21],
            [0x46,0x21,0x80,0x24,0,100,0,0,0,200]).Description.Contains("unit=count"),
            "Windows console includes the decoded unit.");
        Check(Enumerable.Range(0,256).Count(i=>ObdJ1979Mode06.DecodeScale((byte)i,0,0,1)!=null)==79,
            "Historical Annex E definitions, excluding reserved codes.");
        Check(ObdJ1979Mode06.DecodeScale(0x99,0,0,1)==null,
            "Later revision identifiers are not implicitly recognized.");
        Check(ObdJ1979Mode06.DecodeScale(0x16,400,0,1000) is
            { Unit: "degC", Value: 0, Minimum: -40, Maximum: 60 },
            "Unsigned temperature offset.");
        Check(Math.Abs(ObdJ1979Mode06.DecodeScale(0x39,32768,0,65535)!.Value)<1e-9,
            "Percentage offset.");
        Check(ObdJ1979Mode06.DecodeScale(0x2E,2,0,1)==null,
            "Reserved boolean encoding stays raw.");
        return checks;
    }
}
