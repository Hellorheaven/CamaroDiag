using S=CamaroDiag.J2534Bridge.ObdJ1979DpfRegenerationSimulation;
using D=CamaroDiag.J2534Bridge.ObdJ1979Mode08Definition;

namespace CamaroDiag.J2534Bridge;

internal static class ObdJ1979DpfRegenerationSimulationSelfTests
{
    internal static int Run()
    {
        int checks=0;
        void Check(bool condition,string name){
            checks++;
            if(!condition)throw new InvalidOperationException("DPF simulation: "+name);
        }
        const string captivaWorksheet="""{"schema":"camarodiag-gm-dpf-worksheet-v1","profile":"CHEVROLET-CAPTIVA-2009-DIESEL-SERVICE-REGENERATION","preflight":{"applicability_confirmed":true,"diagnostic_system_checked":true,"coolant_level_correct":true,"dtc_check_clear":true,"mechanical_condition_clear":true,"dpf_no_soot_leak":true,"workshop_safety":true,"soot_mass_grams":4.99}}""";
        foreach(var (input,expected) in new[]{
            (captivaWorksheet,true),(captivaWorksheet.Replace("4.99","5"),false),
            (captivaWorksheet.Replace("4.99","-1"),false),(captivaWorksheet.Replace("4.99","null"),false),
            (captivaWorksheet.Replace("\"dtc_check_clear\":true","\"dtc_check_clear\":false"),false),
            (captivaWorksheet.Replace("\"applicability_confirmed\":true","\"applicability_confirmed\":false"),false)}){
            using var evaluated=System.Text.Json.JsonDocument.Parse(ObdGmDpfWorksheetCli.Evaluate(System.Text.Encoding.UTF8.GetBytes(input)));
            var root=evaluated.RootElement;
            Check(root.GetProperty("preflight").GetProperty("diagnostic_checks_satisfied").GetBoolean()==expected,
                "Captiva diagnostic reference boundary and evidence");
            Check(!root.GetProperty("preflight").GetProperty("all_checks_satisfied").GetBoolean(),"Captiva admission contract incomplete even with normal reference checks");
            Check(!root.GetProperty("activation_authorized").GetBoolean()&&!root.GetProperty("mode08_binding_verified").GetBoolean(),
                "Captiva worksheet never authorizes");
        }
        foreach(var invalid in new[]{captivaWorksheet.Replace("4.99","true"),
            captivaWorksheet.Replace("4.99","4.99,\"battery_volts\":12.5"),
            captivaWorksheet.Insert(captivaWorksheet.Length-1,",\"completion\":{}")}){
            bool rejected=false;
            try{ObdGmDpfWorksheetCli.Evaluate(System.Text.Encoding.UTF8.GetBytes(invalid));}
            catch(Exception e) when(e is InvalidDataException or InvalidOperationException or System.Text.Json.JsonException){rejected=true;}
            Check(rejected,"Captiva invalid or cross-profile worksheet rejected");
        }
        const string worksheet="""
            {"schema":"camarodiag-gm-dpf-worksheet-v1","profile":"GM-GH-2010-DIESEL-SERVICE-REGENERATION",
             "preflight":{"applicability_confirmed":true,"active_dtcs":["P2463"],"battery_volts":12.5}}
            """;
        using(var evaluated=System.Text.Json.JsonDocument.Parse(ObdGmDpfWorksheetCli.Evaluate(System.Text.Encoding.UTF8.GetBytes(worksheet)))){
            var root=evaluated.RootElement;var pre=root.GetProperty("preflight");
            Check(!root.GetProperty("activation_authorized").GetBoolean()&&!pre.GetProperty("all_checks_satisfied").GetBoolean(),
                "partial documentary worksheet cannot authorize");
            Check(pre.GetProperty("checks").GetProperty("battery_voltage").GetString()=="SATISFIED"&&
                pre.GetProperty("checks").GetProperty("engine_speed").GetString()=="UNVERIFIED","explicit missing worksheet values");
        }
        const string timedWorksheet="""{"schema":"camarodiag-gm-dpf-worksheet-v1","profile":"GM-GH-2010-DIESEL-SERVICE-REGENERATION","preflight":{"applicability_confirmed":true},"completion":{"before":{"vin":"1G1FA1RXXR0123456","ecu_identity":"ECU-A","calibration_id":"CAL-A","captured_at_ms":100,"completed_regenerations":5},"after":{"vin":"1G1FA1RXXR0123456","ecu_identity":"ECU-A","calibration_id":"CAL-A","captured_at_ms":700000,"completed_regenerations":6},"procedure_completed":true,"p2002_verification_passed":true,"post_service_fluid_levels_verified":true,"regeneration_completed_at_ms":150,"p2002_check_started_at_ms":600150,"ignition_off_at_ms":200,"ignition_on_at_ms":90200}}""";
        foreach(var (input,expected) in new[]{
            (timedWorksheet,"SATISFIED"),
            (timedWorksheet.Replace("600150","600151"),"NOT_SATISFIED"),
            (timedWorksheet.Replace("600150","null"),"UNVERIFIED")}){
            using var evaluated=System.Text.Json.JsonDocument.Parse(ObdGmDpfWorksheetCli.Evaluate(System.Text.Encoding.UTF8.GetBytes(input)));
            var post=evaluated.RootElement.GetProperty("completion");
            Check(post.GetProperty("checks").GetProperty("p2002_timing").GetString()==expected,
                "worksheet P2002 timing "+expected);
            Check(post.GetProperty("documentary_checks_satisfied").GetBoolean()==(expected=="SATISFIED"),
                "worksheet complete only with valid P2002 timing");
            Check(!evaluated.RootElement.GetProperty("physical_completion_verified").GetBoolean(),"documentary timing does not prove physical completion");
        }
        foreach(var invalid in new[]{worksheet.Replace("12.5","true"),worksheet.Replace("12.5","12.5,\"battery_volts\":12.5"),
            worksheet.Replace("12.5","12.5,\"execute\":true")}){
            bool rejected=false;
            try{ObdGmDpfWorksheetCli.Evaluate(System.Text.Encoding.UTF8.GetBytes(invalid));}
            catch(Exception e) when(e is InvalidDataException or InvalidOperationException or System.Text.Json.JsonException){rejected=true;}
            Check(rejected,"invalid worksheet rejected");
        }
        byte[] historyBefore=[0x41,0x88,0x81,0x21,0x43,0,10,0,100,0,20,0,30,0,40];
        byte[] historyAfter=[..historyBefore];
        historyAfter[2]=0;historyAfter[6]=11;historyAfter[8]=102;
        string Audit(byte[] sample,int? distance=2,bool scope=true)=>
            ObdJ1979Mode08Definition.AuditScrHistory(historyBefore,sample,scope,distance);
        Check(Audit(historyAfter)=="CONSISTENT_WITHIN_BLOCK","SCR history remains consistent");
        Check(Audit(historyAfter,null)=="CONTEXT_UNVERIFIED","missing distance");
        Check(Audit(historyAfter,2,false)=="CONTEXT_UNVERIFIED","unverified scope");
        Check(Audit(historyAfter,9900)=="DISTANCE_COUNTER_MISMATCH","contradictory one-block rotation");
        Check(Audit(historyAfter,39900)=="ROTATION_UNVERIFIED","rotation beyond retained history");
        Check(Audit(historyAfter[..^1])=="INVALID_HISTORY_RECORD","truncated SCR history");
        foreach(var (index,value,expected) in new (int,byte,string)[]{
            (8,101,"DISTANCE_COUNTER_MISMATCH"),(6,9,"ACTIVE_COUNTER_MISMATCH"),
            (6,13,"ACTIVE_COUNTER_MISMATCH"),(3,0x20,"CURRENT_HISTORY_BITS_LOST"),
            (3,0x41,"OLDER_HISTORY_CHANGED"),(14,39,"OLDER_HISTORY_CHANGED")}){
            byte[] sample=[..historyAfter];sample[index]=value;
            Check(Audit(sample)==expected,"SCR audit "+expected);
        }
        var gm=new ObdGmDpfServicePreflight.Evidence(true,["P2463"],12.5,800,120,130,90,
            true,true,50,true,true,true);
        var ready=ObdGmDpfServicePreflight.Assess(gm);
        Check(ready.AllChecksSatisfied&&!ready.Mode08BindingVerified&&!ready.ActivationAuthorized,
            "documentary GM readiness is not dispatch authorization");
        foreach(var invalid in new[]{gm with {ApplicabilityConfirmed=false},gm with {ActiveDtcs=[]},
            gm with {ActiveDtcs=["P0300"]},gm with {BatteryVolts=10},gm with {Rpm=1250.25},
            gm with {Egt1C=400},gm with {Egt2C=double.NaN},gm with {Ect1C=69},
            gm with {PedalsReleased=false},gm with {ParkedWithBrake=null},
            gm with {FuelPercent=15},gm with {WorkshopSafetyVerified=false},
            gm with {ServiceProcedureIndicated=null},gm with {FluidLevelsVerified=false}}){
            var assessed=ObdGmDpfServicePreflight.Assess(invalid);
            Check(!assessed.AllChecksSatisfied&&!assessed.ActivationAuthorized,"GM readiness evidence rejected");
        }
        foreach(double value in new[]{-273.15,-1000.0,double.NegativeInfinity}){
            foreach(var (e,key) in new[]{(gm with {Egt1C=value},"egt_sensor_1"),
                (gm with {Egt2C=value},"egt_sensor_2")}){
                var checkedEgt=ObdGmDpfServicePreflight.Assess(e);
                Check(checkedEgt.Checks[key]==ObdGmDpfServicePreflight.State.UNVERIFIED&&
                    !checkedEgt.AllChecksSatisfied&&!checkedEgt.ActivationAuthorized,"impossible EGT is unverified");
            }
        }
        Check(ObdGmDpfServicePreflight.Assess(gm with {Egt1C=-20,Egt2C=-20}).AllChecksSatisfied,
            "plausible subzero temperatures retain documentary semantics");
        var beforeGm=new ObdGmDpfServicePreflight.CompletionSample("1G1FA1RXXR0123456","ECU-A","CAL-A",100,5);
        var afterGm=beforeGm with {CapturedAtMs=200000,CompletedRegenerations=6};
        var gmCompletion=new ObdGmDpfServicePreflight.CompletionEvidence(beforeGm,afterGm,true,true,true,150,100000,200,90200);
        var gmResult=ObdGmDpfServicePreflight.AssessCompletion(gmCompletion);
        Check(gmResult.DocumentaryChecksSatisfied&&!gmResult.PhysicalCompletionVerified&&!gmResult.Mode08BindingVerified,
            "documentary counter increment does not prove physical completion");
        foreach(var (sample,expected) in new[]{
            (afterGm with {CompletedRegenerations=5},"UNCHANGED"),
            (afterGm with {CompletedRegenerations=4},"COUNTER_DECREASED"),
            (afterGm with {CompletedRegenerations=7},"UNEXPECTED_INCREMENT"),
            (afterGm with {CompletedRegenerations=null},"UNVERIFIED"),
            (afterGm with {CalibrationId="CAL-B"},"SCOPE_MISMATCH"),
            (afterGm with {EcuIdentity="ECU-B"},"SCOPE_MISMATCH"),
            (afterGm with {Vin="2G1FA1RXXR0123456"},"SCOPE_MISMATCH"),
            (afterGm with {CapturedAtMs=100},"ORDER_UNVERIFIED")}){
            var result=ObdGmDpfServicePreflight.AssessCompletion(gmCompletion with {After=sample});
            Check(result.CounterState==expected&&!result.DocumentaryChecksSatisfied,"GM counter evidence: "+expected);
        }
        foreach(var invalidTiming in new[]{gmCompletion with {RegenerationCompletedAtMs=null},
            gmCompletion with {P2002CheckStartedAtMs=null},gmCompletion with {RegenerationCompletedAtMs=100},
            gmCompletion with {P2002CheckStartedAtMs=149},gmCompletion with {P2002CheckStartedAtMs=200001}})
            Check(!ObdGmDpfServicePreflight.AssessCompletion(invalidTiming).DocumentaryChecksSatisfied,"P2002 timing incomplete");
        foreach(var invalidIgnition in new[]{gmCompletion with {IgnitionOffAtMs=null},gmCompletion with {IgnitionOnAtMs=null},
            gmCompletion with {IgnitionOffAtMs=149},gmCompletion with {IgnitionOnAtMs=90199},
            gmCompletion with {IgnitionOnAtMs=100001},gmCompletion with {IgnitionOnAtMs=199}})
            Check(!ObdGmDpfServicePreflight.AssessCompletion(invalidIgnition).DocumentaryChecksSatisfied,"Ignition cycle incomplete");
        var timingBoundary=gmCompletion with {After=afterGm with {CapturedAtMs=700000},P2002CheckStartedAtMs=600150};
        Check(ObdGmDpfServicePreflight.AssessCompletion(timingBoundary).DocumentaryChecksSatisfied,"P2002 timing boundary");
        Check(!ObdGmDpfServicePreflight.AssessCompletion(timingBoundary with {P2002CheckStartedAtMs=600151}).DocumentaryChecksSatisfied,"P2002 timing late");
        foreach(var invalid in new[]{gmCompletion with {ProcedureCompleted=false},
            gmCompletion with {P2002VerificationPassed=null},gmCompletion with {PostServiceFluidLevelsVerified=false}}){
            Check(!ObdGmDpfServicePreflight.AssessCompletion(invalid).DocumentaryChecksSatisfied,
                "GM post-service evidence incomplete");
        }
        foreach(var legacy in new[]{false,true}){
            var scope=new S.Scope("1G1FA1RXXR0123456",legacy?"10":"7E8",legacy);
            var baseline=new D.DpfAssessment("ADVERTISED",4,"NOT_IN_PROGRESS","ACTIVE",0,1000,[]);
            var preflight=new S.Preflight(scope,baseline,100,250,true,true,true,true,true);
            var sim=new S(scope,300,500);
            foreach(var bad in new[]{preflight with {Consent=false},preflight with {IntentPersisted=false},
                preflight with {BaselinePersisted=false},preflight with {StopProcedureKnown=false},
                preflight with {ProfileConditionsMet=false},preflight with {CapturedAtMs=151},
                preflight with {ValidUntilMs=150},preflight with {Baseline=baseline with {Rpm=double.NaN}},
                preflight with {Baseline=baseline with {SpeedKmh=-1}},preflight with {Baseline=baseline with {FuelType=0}},
                 preflight with {Baseline=baseline with {FuelType=0x18}},preflight with {Baseline=baseline with {FuelType=0xFF}},
                preflight with {Baseline=baseline with {Support="UNVERIFIED"}},
                preflight with {Baseline=baseline with {Regeneration="IN_PROGRESS"}}}){
                Check(sim.Begin(bad,150) is null&&!sim.Attempted,"invalid preflight");
            }
            var q=sim.Begin(preflight,150)!;
            var ack=q.ToArray();ack[0]=0x48;
            Check(sim.Attempted&&sim.State==S.Phase.AwaitingReply&&sim.Begin(preflight,151) is null,"one attempt");
            sim.ObserveReply(scope,q,[0x7f,8,0x78],160);
            Check(sim.State==S.Phase.ResponsePending&&!sim.RetryAllowed,"pending without retry");
            sim.ObserveReply(scope,q,ack,170);
            Check(sim.State==S.Phase.Acknowledged&&!sim.CompletionVerified,"ACK is not completion");
            sim.ObserveReadback(scope,baseline,180);
            Check(sim.State==S.Phase.Acknowledged,"no observed change");
            sim.ObserveReadback(scope,baseline with {Regeneration="IN_PROGRESS"},190);
            Check(sim.State==S.Phase.RegenerationObserved,"active observed");
            sim.ObserveReadback(scope,baseline,200);
            Check(sim.State==S.Phase.ReturnToInactiveObserved&&!sim.CompletionVerified&&
                !sim.PhysicalExecutionAuthorized&&!sim.RetryAllowed,"observation not proof");
            foreach(var variant in new[]{0,1,2,3,4,5}){
                var fail=new S(scope,300,500);
                var tx=fail.Begin(preflight,150)!;
                switch(variant){
                    case 0:fail.ObserveReply(scope,tx,[0x7f,8,0x22],160);break;
                    case 1:fail.ObserveReply(scope,tx,ack,300);break;
                    case 2:fail.ObserveReply(scope with {Responder=legacy?"11":"7E9"},tx,ack,160);break;
                    case 3:tx[1]=1;fail.ObserveReply(scope,tx,ack,160);break;
                    case 4:fail.ObserveReply(scope,tx,[0x48],160);break;
                    case 5:fail.Interrupt("LINK_LOST");break;
                }
                Check(fail.State==(variant==0?S.Phase.Refused:S.Phase.Uncertain)&&
                    fail.Begin(preflight,170) is null&&!fail.RetryAllowed,"terminal failure");
            }
            foreach(var pending in new[]{false,true}){
                var silent=new S(scope,300,500);
                var tx=silent.Begin(preflight,150)!;
                if(pending)silent.ObserveReply(scope,tx,[0x7f,8,0x78],160);
                silent.AdvanceTime(300);
                Check(silent.State==S.Phase.Uncertain&&silent.Reason=="RESPONSE_DEADLINE_EXPIRED"&&!silent.RetryAllowed,"silent response window");
                silent.ObserveReply(scope,tx,ack,301);
                Check(silent.State==S.Phase.Uncertain,"late ACK ignored");
            }
            var bounded=new S(scope,300,500);var bq=bounded.Begin(preflight,150)!;
            bounded.ObserveReply(scope,bq,ack,160);
            bounded.AdvanceTime(310);
            bounded.ObserveReadback(scope,baseline with {Regeneration="IN_PROGRESS"},310);
            Check(bounded.State==S.Phase.RegenerationObserved,"clock tick is not an observation");
            bounded.AdvanceTime(500);
            Check(bounded.State==S.Phase.AcknowledgedReadbackUncertain&&bounded.Reason=="READBACK_DEADLINE_EXPIRED","silent readback window");
            var lateRead=new S(scope,300,500);var lq=lateRead.Begin(preflight,150)!;
            lateRead.ObserveReply(scope,lq,ack,160);
            lateRead.ObserveReadback(scope,baseline,500);
            Check(lateRead.State==S.Phase.AcknowledgedReadbackUncertain,"late readback");
            var clock=new S(scope,300,500);clock.Begin(preflight,150);
            clock.AdvanceTime(149);
            Check(clock.Reason=="CLOCK_REGRESSION"&&clock.State==S.Phase.Uncertain,"clock regression");
            var wrong=new S(scope,300,500);var req=wrong.Begin(preflight,150)!;
            wrong.ObserveReply(scope,req,ack,160);
            wrong.ObserveReadback(scope,baseline with {Rpm=double.PositiveInfinity},170);
            Check(wrong.State==S.Phase.AcknowledgedReadbackUncertain,"invalid readback");
        }
        foreach(var source in new[]{"","7DF","7E0","7F0","18DAF1F1","18DAF1FE","18DAF1FF"})
            Check(!new S.Scope("1G1FA1RXXR0123456",source,false).Valid,"invalid CAN source");
        return checks;
    }
}
