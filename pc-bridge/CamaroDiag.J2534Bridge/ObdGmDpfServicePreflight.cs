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
    internal static Assessment Assess(Evidence e)
    {
        if(!e.ApplicabilityConfirmed)return new(new Dictionary<string,State>{
            ["profile_applicability"]=State.UNVERIFIED});
        return new(new Dictionary<string,State>{
            ["profile_applicability"]=State.SATISFIED,
            ["active_dtcs"]=Flag(e.ActiveDtcs is null?null:e.ActiveDtcs.Count>0&&e.ActiveDtcs.All(x=>x is "P2463" or "P244B")),
            ["battery_voltage"]=Number(e.BatteryVolts,x=>x>10),
            ["engine_speed"]=Number(e.Rpm,x=>x is >=600 and <=1250),
            ["egt_sensor_1"]=Number(e.Egt1C,x=>x<400),
            ["egt_sensor_2"]=Number(e.Egt2C,x=>x<400),
            ["coolant_sensor_1"]=Number(e.Ect1C,x=>x is >=70 and <=115),
            ["pedals_released"]=Flag(e.PedalsReleased),
            ["park_and_parking_brake"]=Flag(e.ParkedWithBrake),
            ["fuel_level"]=Number(e.FuelPercent,x=>x>15&&x<=100),
            ["service_procedure_indicated"]=Flag(e.ServiceProcedureIndicated),
            ["workshop_safety"]=Flag(e.WorkshopSafetyVerified),
            ["fluid_levels"]=Flag(e.FluidLevelsVerified)
        });
    }
}
