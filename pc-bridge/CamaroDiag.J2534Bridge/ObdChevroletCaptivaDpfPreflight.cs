namespace CamaroDiag.J2534Bridge;

// Documentary Chevrolet Captiva 2009 diesel observations only.
// No generic PID mapping, adapter, OEM dispatch or SAE binding.
internal static class ObdChevroletCaptivaDpfPreflight
{
    internal const string Profile="CHEVROLET-CAPTIVA-2009-DIESEL-SERVICE-REGENERATION";
    internal const string Source="https://gm.saturn.team/Chevrolet/Captiva/2009/99/10/7709/161997";
    internal sealed record Evidence(bool ApplicabilityConfirmed=false,
        bool? DiagnosticSystemChecked=null,
        bool? CoolantLevelCorrect=null,
        bool? DtcCheckClear=null,
        bool? MechanicalConditionClear=null,
        bool? DpfNoSootLeak=null,
        bool? WorkshopSafety=null,
        double? SootMassGrams=null);
    internal sealed record Assessment(IReadOnlyDictionary<string,ObdGmDpfServicePreflight.State> Checks)
    {
        // Normal documentary observations do not establish routine admission.
        internal bool AllChecksSatisfied=>false;
        internal bool DiagnosticChecksSatisfied=>Checks.Count==8&&Checks.Values.All(x=>x==ObdGmDpfServicePreflight.State.SATISFIED);
        internal bool Mode08BindingVerified=>false;
        internal bool ActivationAuthorized=>false;
    }
    internal static Assessment Assess(Evidence e)
    {
        static ObdGmDpfServicePreflight.State Flag(bool? b)=>b switch {
            true=>ObdGmDpfServicePreflight.State.SATISFIED,false=>ObdGmDpfServicePreflight.State.NOT_SATISFIED,
            _=>ObdGmDpfServicePreflight.State.UNVERIFIED};
        if(!e.ApplicabilityConfirmed)return new(new Dictionary<string,ObdGmDpfServicePreflight.State>{
            ["profile_applicability"]=Flag(null)});
        var mass=e.SootMassGrams;
        return new(new Dictionary<string,ObdGmDpfServicePreflight.State>{
            ["profile_applicability"]=Flag(true),
            ["diagnostic_system_checked"]=Flag(e.DiagnosticSystemChecked),
            ["coolant_level_correct"]=Flag(e.CoolantLevelCorrect),
            ["dtc_check_clear"]=Flag(e.DtcCheckClear),
            ["mechanical_condition_clear"]=Flag(e.MechanicalConditionClear),
            ["dpf_no_soot_leak"]=Flag(e.DpfNoSootLeak),
            ["workshop_safety"]=Flag(e.WorkshopSafety),
            ["soot_mass_grams"]=Flag(mass is double m&&double.IsFinite(m)&&m>=0?m<5:null)
        });
    }
}
