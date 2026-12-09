namespace CamaroDiag.J2534Bridge;

/// <summary>Read-only documentary assessment, GM 2010 G/H full-size van
/// diesel electrical manual A-43/A-44. No Mode 08/OEM dispatch binding.
/// OEM measurements must be independently attributed to the selected ECU.
/// </summary>
internal static class ObdGmDpfServicePreflight
{
    internal const string Profile="GM-GH-2010-DIESEL-SERVICE-REGENERATION";
    internal const string Source="https://www.gmupfitter.com/wp-content/uploads/2021/05/2010_GH_Van_Elec_1_7_D1_100813.pdf#page=53";
    internal enum State { SATISFIED,NOT_SATISFIED,UNVERIFIED }
    internal sealed record Evidence(
        bool ApplicabilityConfirmed=false,IReadOnlyCollection<string>? ActiveDtcs=null,
        double? BatteryVolts=null,double? Rpm=null,double? Egt1C=null,double? Egt2C=null,double? Ect1C=null,
        bool? PedalsReleased=null,bool? ParkedWithBrake=null,double? FuelPercent=null,
        bool? ServiceProcedureIndicated=null,bool? WorkshopSafetyVerified=null,bool? FluidLevelsVerified=null);
    internal sealed record Assessment(IReadOnlyDictionary<string,State> Checks)
    {
        internal bool AllChecksSatisfied=>Checks.Count==13&&Checks.Values.All(x=>x==State.SATISFIED);
        internal bool Mode08BindingVerified=>false;
        internal bool ActivationAuthorized=>false;
    }
    private static State Flag(bool? value)=>value switch {
        true=>State.SATISFIED,false=>State.NOT_SATISFIED,_=>State.UNVERIFIED};
    private static State Number(double? value,Func<double,bool> valid)=>
        value is double d&&double.IsFinite(d)?Flag(valid(d)):State.UNVERIFIED;
    // Physically impossible EGT evidence cannot satisfy an upper-bound check.
    private static State ExhaustTemperature(double? value)=>
        value is double d && d<=-273.15 ? State.UNVERIFIED : Number(value,x=>x<400);
    internal static Assessment Assess(Evidence e)
    {
        if(!e.ApplicabilityConfirmed)return new(new Dictionary<string,State>{
            ["profile_applicability"]=State.UNVERIFIED});
        return new(new Dictionary<string,State>{
            ["profile_applicability"]=State.SATISFIED,
            ["active_dtcs"]=Flag(e.ActiveDtcs is null?null:e.ActiveDtcs.Count>0&&e.ActiveDtcs.All(x=>x is "P2463" or "P244B")),
            ["battery_voltage"]=Number(e.BatteryVolts,x=>x>10),
            ["engine_speed"]=Number(e.Rpm,x=>x is >=600 and <=1250),
            ["egt_sensor_1"]=ExhaustTemperature(e.Egt1C),
            ["egt_sensor_2"]=ExhaustTemperature(e.Egt2C),
            ["coolant_sensor_1"]=Number(e.Ect1C,x=>x is >=70 and <=115),
            ["pedals_released"]=Flag(e.PedalsReleased),
            ["park_and_parking_brake"]=Flag(e.ParkedWithBrake),
            ["fuel_level"]=Number(e.FuelPercent,x=>x>15&&x<=100),
            ["service_procedure_indicated"]=Flag(e.ServiceProcedureIndicated),
            ["workshop_safety"]=Flag(e.WorkshopSafetyVerified),
            ["fluid_levels"]=Flag(e.FluidLevelsVerified)
        });
    }

    // A-44: OEM counter evidence only, not a standardized PID or proof of causation.
    internal sealed record CompletionSample(string Vin,string EcuIdentity,string CalibrationId,
        long CapturedAtMs,long? CompletedRegenerations)
    {
        internal bool Valid=>System.Text.RegularExpressions.Regex.IsMatch(Vin??"",@"\A[A-HJ-NPR-Z0-9]{17}\z")&&
            !string.IsNullOrWhiteSpace(EcuIdentity)&&!string.IsNullOrWhiteSpace(CalibrationId)&&
            CapturedAtMs>=0&&CompletedRegenerations is >=0;
    }
    internal sealed record CompletionEvidence(CompletionSample? Before,CompletionSample? After,
        bool? ProcedureCompleted=null,bool? P2002VerificationPassed=null,bool? PostServiceFluidLevelsVerified=null);
    internal sealed record CompletionAssessment(string CounterState,IReadOnlyDictionary<string,State> Checks)
    {
        internal bool DocumentaryChecksSatisfied=>CounterState=="INCREASED_BY_ONE"&&
            Checks.Count==3&&Checks.Values.All(x=>x==State.SATISFIED);
        internal bool PhysicalCompletionVerified=>false;
        internal bool Mode08BindingVerified=>false;
    }
    internal static CompletionAssessment AssessCompletion(CompletionEvidence e)
    {
        var a=e.Before;var b=e.After;
        string counter=a is null||b is null||!a.Valid||!b.Valid?"UNVERIFIED":
            a.Vin!=b.Vin||a.EcuIdentity!=b.EcuIdentity||a.CalibrationId!=b.CalibrationId?"SCOPE_MISMATCH":
            b.CapturedAtMs<=a.CapturedAtMs?"ORDER_UNVERIFIED":
            b.CompletedRegenerations<a.CompletedRegenerations?"COUNTER_DECREASED":
            b.CompletedRegenerations==a.CompletedRegenerations?"UNCHANGED":
            b.CompletedRegenerations-a.CompletedRegenerations==1?"INCREASED_BY_ONE":"UNEXPECTED_INCREMENT";
        return new(counter,new Dictionary<string,State>{
            ["procedure_completed"]=Flag(e.ProcedureCompleted),
            ["p2002_verification"]=Flag(e.P2002VerificationPassed),
            ["post_service_fluid_levels"]=Flag(e.PostServiceFluidLevelsVerified)
        });
    }
}
