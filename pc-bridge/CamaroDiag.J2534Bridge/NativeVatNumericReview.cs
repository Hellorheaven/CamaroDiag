using System.Text;
using System.Security.Cryptography;
using System.Collections;
using System.IO.Compression;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

/// <summary>Local targeted VAT graph reader. Not a complete VAT validator or executable OEM profile.</summary>
internal static class NativeVatNumericReview
{
    internal const string Command="--inspect-vat-numeric";
    private const int MaxFile=512*1024*1024, MaxRecords=2_000_000, MaxTargets=100_000;
    private static readonly HashSet<uint> Languages=[1,5,7,8,10,15,16,17,18,23,26,28,29,30,31];
    private static readonly HashSet<string> EcmLabels=["Fuel Composition Sensor","Fuel Composition Learn",
        "Fuel Composition Reset","Fuel Alcohol Content","ECM Odometer","Calibration History Buffer"];
    private static readonly HashSet<string> HvacLabels=["Blower Motor Switch","A/C Switch","Air Recirculation Mode Switch",
        "Air Recirculation Door Motor Direction","Recirculation Door","Mode Door Motor Command","Mode Door Position",
        "Left Temperature Door Motor Direction","Left Temperature Door Position","Rear Defog","A/C Indicator",
        "Air Recirculation LED","Front Defrost Indicator","Rear Defog Indicator","Rear Defogger Indicator",
        "Blower Speed Indicator 1-6","HVAC Actuators","HVAC Afterblow Configuration","A/C Compressor Clutch Status",
        "A/C Request Signal","Blower Motor Speed","Desired Left Temperature","Desired Left Temperature Motor Door Position",
        "Front Defrost Switch","Floor Mode Switch","Bi-level Switch","Instrument Panel Vents switch",
        "Rear Defogger Switch","Recirculation Door Motor Direction"];
    private static readonly HashSet<string> HvacModules=["HVAC Control Module",
        "Heating, Ventilation and Air Conditioning Control Module","Heating Ventilation and Air Conditioning Control Module",
        "Remote Heater and Air Conditioning Control Module"];
    private static readonly Regex KeyPattern=new(@"\A[0-9]+_[0-9]+(?:_[0-9]+)*\z",RegexOptions.CultureInvariant);
    private sealed record Definition(int position,(int key,int label) key,int numeric,int a,int b,int? extension);
    private sealed record ScalarField(int index,int tag,double value);
    private sealed record ObjectCandidate(int position,ScalarField[] scalarFields);
    private sealed record VehicleChoice(int vehicleRowPosition,int rootGroupPosition,int carrierRowPosition,int questionGroupPosition,string question,int choiceRowPosition,string choice);
    private sealed record DirectoryRow(int rowPosition,string label,int? childGroupPosition,int[] indexPositions);
    private static readonly HashSet<string> DirectoryLabels=["2012 Chevrolet Camaro (Global)","2012 Chevrolet Camaro (China)","3.6L (LFX)","6.2L (L99)","6.2L (LS3)","6.2L (LSA)","Automatic","Manual","Engine Identifier","Transmission Type"];
    private const string LfxRule="BCD(Model Year,2012,=)&&BCD(Engine Identifier,3.6L (LFX),=)";
    private const string ZetaRule="BCD(Vehicle Menu,Global Zeta - GMX521,=)&&BCD(Module Data Node,Engine Control Module$E39 - 6cyl,=)";
    private const string T43Choice="Transmission Control Module$TCM - T43-6L",FpcmChoice="Fuel Pump Control Module$FPCM";
    private sealed record FamilySource(NavigationReference reference,int moduleNodePosition,int choiceArrayPosition,int choiceObjectPosition,int familyStringPosition,string family);
    private static int FamilyKind(string? text)
    {
        if(text==null)return 0;
        foreach(var (suffix,kind) in new[]{("E39",1),("E39A",2)})
        {
            string prefix="Engine Control Module$"+suffix;
            if(text.StartsWith(prefix,StringComparison.Ordinal)&&(text.Length==prefix.Length||
                !(char.IsLetterOrDigit(text[prefix.Length])||text[prefix.Length]=='_')))return kind;
        }
        return 0;
    }
    private sealed record SelectionSource(string kind,int objectPosition,int conditionStringPosition,int[] arrayPositions,NavigationReference[] navigationReferences);
    private sealed record NavigationReference(int rootPosition,int statePosition,int targetPosition);
    private sealed record MenuEdge(int target,int array,int row,int? parentType);
    private sealed record MenuPath(NavigationReference reference,int arrayPosition,int labelRowPosition,int? parentType);
    private sealed record Row(int definitionPosition,int keyStringPosition,int labelStringPosition,int moduleStringPosition,
        int numericArrayPosition,int numericObjectPosition,int[] conversionArrayPositions,
        string definitionKey,string module,string label,int[] moduleLabelObjectPositions,bool linkedControlParent,
        double[] numericFields,int?[] conversionArrayCounts,
        ObjectCandidate?[] conversionObjects,ObjectCandidate[] controlParents,NavigationReference[] moduleNavigationReferences,MenuPath[] menuNavigationPaths,NavigationReference[] definitionNavigationReferences,int[] sharedFamilySourceIndices,int[] sharedSelectionSourceIndices);
    private sealed record Report(string sourceVatSha256,long sourceVatBytes,int stringGroups,int graphObjects,int graphArrays,int matchedDefinitions,
        int unresolvedDefinitions,int typedArrayMismatches,bool navigationIndexed,bool truncated,DirectoryRow[] directoryRows,VehicleChoice[] vehicleChoices,SelectionSource[] selectionSources,FamilySource[] familySources,Row[] rows)
    {
        public string schema=>"camarodiag-vat-local-numeric-v1";
        public bool fullVatValidated=>false;
        public bool vehicleApplicabilityVerified=>false;
        public bool permitsTransmission=>false;
    }
    private static void Need(bool condition)
    {
        if(!condition)throw new InvalidDataException("Invalid or unsupported VAT section.");
    }
    private static Report Inspect(Stream stream,CancellationToken cancel=default)
    {
        Need(stream.CanSeek && stream.Length>=84 && stream.Length<=MaxFile);
        stream.Position=0;
        string sourceHash=HashStream(stream,cancel);
        stream.Position=0;
        using var r=new BinaryReader(stream,Encoding.Unicode,true);
        uint[] h=new uint[21];for(int i=0;i<h.Length;i++)h[i]=r.ReadUInt32();
        Need(h[0]==0x4FF&&h[1]==0&&h[4]==2&&h[6]==15&&h[7]==96&&h[2]+20L==stream.Length);
        int begin=checked((int)h[9]),end=checked((int)h[10]),graph=checked((int)h[13]),limit=checked((int)h[15]);
        Need(begin>=84&&begin<end&&end<=graph&&graph<limit&&limit<=stream.Length&&
            begin%2==0&&end%2==0&&(limit-graph)%4==0&&h[8] is >=1 and <=MaxRecords);
        int U32(int boundary){Need(stream.Position+4<=boundary);return checked((int)r.ReadUInt32());}
        int U16(int boundary){Need(stream.Position+2<=boundary);return r.ReadUInt16();}
        double Number(int boundary){Need(stream.Position+8<=boundary);double d=r.ReadDouble();Need(double.IsFinite(d));return d;}
        int Pointer(double d){Need(d>=graph&&d<limit&&d==Math.Truncate(d)&&((int)d-graph)%4==0);return (int)d;}
        stream.Position=begin;
        var strings=new Dictionary<int,string>();
        var directoryStrings=new Dictionary<int,string>();
        var ecuRootLabels=new HashSet<int>();
        var keys=new HashSet<int>();var english=new HashSet<int>();
        int groups=0;uint seen=0;
        var chars=new char[4096];
        while(stream.Position<end)
        {
            cancel.ThrowIfCancellationRequested();
            int at=(int)stream.Position;uint lang=(uint)U32(end);int flag=U16(end);
            Need(Languages.Contains(lang)&&flag<=1);
            if(lang==1){Need(++groups<=h[8]);seen=0;english.Add(at);}
            Need(groups>0&&(seen&(1u<<(int)lang))==0);seen|=1u<<(int)lang;
            int n=0,c;
            while((c=U16(end))!=0){Need(n<chars.Length);if(lang==1)chars[n]=(char)c;n++;}
            if(lang==1)
            {
                string t=new(chars,0,n);
                if(n<=64&&KeyPattern.IsMatch(t))keys.Add(at);
                if(DirectoryLabels.Contains(t))directoryStrings.Add(at,t);
                if(t.Split('/',2)[0]=="Navigation ECU ID")ecuRootLabels.Add(at);
                if(t=="Engine Control Module"||HvacModules.Contains(t)||EcmLabels.Contains(t)||HvacLabels.Contains(t)||t is LfxRule or ZetaRule or T43Choice or FpcmChoice or "Module Data Node"||FamilyKind(t)!=0)
                    strings.Add(at,t);
            }
        }
        Need(stream.Position==end&&groups==h[8]);
        bool Exact(double d,HashSet<int> set)=>d>=0&&d<=int.MaxValue&&d==Math.Truncate(d)&&set.Contains((int)d);
        string? Label(double d)=>d>=0&&d<=int.MaxValue&&d==Math.Truncate(d)&&strings.TryGetValue((int)d,out var v)?v:null;
        // Observed directory framing + index only; no selection conditions are evaluated.
        var navigation=new Dictionary<int,List<NavigationReference>>();
        var pendingNavigation=new HashSet<int>();
        var ecuRoots=new HashSet<int>();
        bool navigationIndexed=h[11]!=0;
        var selectedDirectoryRows=new SortedDictionary<int,(string label,int? child,List<int> entries)>();
        bool directoryTruncated=false;int directoryEntries=0;
        var vehicleChoices=new List<VehicleChoice>();
        if(navigationIndexed)
        {
            int rootStart=checked((int)h[12]), roots=checked((int)h[11]);
            Need(roots is >=1 and <=128&&end+44<=rootStart&&rootStart<graph);
            stream.Position=end;
            uint[] directory=new uint[11];for(int i=0;i<11;i++)directory[i]=r.ReadUInt32();
            int recordStart=end+44,propertyStart=checked((int)directory[9]),childStart=checked((int)directory[10]),indexStart=checked((int)directory[5]);
            Need(recordStart<propertyStart&&propertyStart<childStart&&childStart<indexStart&&indexStart<=rootStart&&
                (propertyStart-recordStart)%44==0&&(childStart-propertyStart)%8==0&&(indexStart-childStart)%16==0&&
                (rootStart-indexStart)%12==0);
            int n=(rootStart-indexStart)/12;
            Need(n is >=1 and <=500_000&&(long)rootStart+roots*56L<=graph);
            int rowCount=(propertyStart-recordStart)/44;
            Need(rowCount is >=1 and <=500_000);
            var rowChildren=new int[rowCount];
            stream.Position=recordStart;
            for(int i=0;i<rowCount;i++)
            {
                cancel.ThrowIfCancellationRequested();
                int at=(int)stream.Position;
                r.ReadUInt32();uint name=r.ReadUInt32();stream.Position+=32;
                uint child=r.ReadUInt32();
                Need(name==0||(name<=int.MaxValue&&english.Contains((int)name)));
                Need(child==0||(child>=(uint)childStart&&child<(uint)indexStart&&(child-(uint)childStart)%16==0));
                rowChildren[i]=(int)child;
                if(name<=int.MaxValue&&directoryStrings.TryGetValue((int)name,out var label))
                {
                    if(selectedDirectoryRows.Count>=4096){directoryTruncated=true;continue;}
                    selectedDirectoryRows.Add(at,(label,child==0?null:(int)child,new()));
                }
            }
            int groupCount=(indexStart-childStart)/16;
            Need(groupCount is >=1 and <=500_000);
            var groupsByPosition=new (string? question,int first,int count)[groupCount];
            stream.Position=childStart;
            for(int i=0;i<groupCount;i++)
            {
                cancel.ThrowIfCancellationRequested();
                uint name=r.ReadUInt32(),prompt=r.ReadUInt32();int count=U32(indexStart),first=U32(indexStart);
                Need((name==0||(name<=int.MaxValue&&english.Contains((int)name)))&&
                    (prompt==0||(prompt<=int.MaxValue&&english.Contains((int)prompt))));
                Need(count>=1&&count<=rowCount&&first>=recordStart&&first<propertyStart&&
                    (first-recordStart)%44==0&&(long)first+count*44L<=propertyStart);
                groupsByPosition[i]=(directoryStrings.GetValueOrDefault((int)name),first,count);
            }
            // Only the directly observed vehicle -> carrier -> question -> choice relation.
            // No Cartesian product or evaluation of opaque selection rules.
            int visits=0;
            foreach(var vehicle in selectedDirectoryRows)
            {
                if(vehicle.Value.label is not ("2012 Chevrolet Camaro (Global)" or "2012 Chevrolet Camaro (China)")||vehicle.Value.child is not int rootGroup)continue;
                var root=groupsByPosition[(rootGroup-childStart)/16];
                int emitted=0;
                for(int i=0;i<root.count;i++)
                {
                    cancel.ThrowIfCancellationRequested();
                    if(++visits>1_000_000){directoryTruncated=true;break;}
                    int carrier=root.first+i*44;
                    int questionGroup=rowChildren[(carrier-recordStart)/44];
                    if(questionGroup==0)continue;
                    var q=groupsByPosition[(questionGroup-childStart)/16];
                    if(q.question is not ("Engine Identifier" or "Transmission Type"))continue;
                    for(int j=0;j<q.count;j++)
                    {
                        if(++visits>1_000_000){directoryTruncated=true;break;}
                        int choice=q.first+j*44;
                        if(!selectedDirectoryRows.TryGetValue(choice,out var row))continue;
                        bool valid=q.question=="Engine Identifier"?row.label is "3.6L (LFX)" or "6.2L (L99)" or "6.2L (LS3)" or "6.2L (LSA)":row.label is "Automatic" or "Manual";
                        if(!valid)continue;
                        if(emitted>=128||vehicleChoices.Count>=4096){directoryTruncated=true;break;}
                        vehicleChoices.Add(new(vehicle.Key,rootGroup,carrier,questionGroup,q.question,choice,row.label));emitted++;
                    }
                    if(visits>1_000_000||emitted>=128||vehicleChoices.Count>=4096){directoryTruncated=true;break;}
                }
                if(visits>1_000_000||vehicleChoices.Count>=4096){directoryTruncated=true;break;}
            }
            stream.Position=indexStart;
            var entries=new List<(int root,uint state,int target)>();
            for(int i=0;i<n;i++)
            {
                cancel.ThrowIfCancellationRequested();
                int root=U32(rootStart);uint state=r.ReadUInt32();int target=U32(rootStart);
                if(root==0&&state==0)
                {
                    Need(target>=recordStart&&target<propertyStart&&(target-recordStart)%44==0);
                    if(selectedDirectoryRows.TryGetValue(target,out var row))
                    {
                        if(row.entries.Count>=128||directoryEntries>=4096)directoryTruncated=true;
                        else{row.entries.Add((int)stream.Position-12);directoryEntries++;}
                    }
                    continue;
                }
                Need(root>=rootStart&&root<rootStart+roots*56&&(root-rootStart)%56==0&&target>=graph&&target<limit&&(target-graph)%4==0);
                entries.Add((root,state,target));pendingNavigation.Add(target);
            }
            int next=rootStart+roots*56,totalStates=0;
            var counts=new int[roots];
            for(int i=0;i<roots;i++)
            {
                cancel.ThrowIfCancellationRequested();
                r.ReadUInt32();int rootLabel=U32(graph);Need(english.Contains(rootLabel));
                if(ecuRootLabels.Contains(rootLabel))ecuRoots.Add(rootStart+i*56);
                stream.Position+=16;
                int count=U32(graph),pointer=U32(graph);stream.Position+=24;
                Need(count is >=1 and <=100_000&&totalStates<=500_000-count&&pointer==next&&(long)next+count*28L<=graph);
                counts[i]=count;totalStates+=count;next+=count*28;
            }
            var states=new Dictionary<(int root,uint id),int>();
            for(int i=0;i<roots;i++)for(int j=0;j<counts[i];j++)
            {
                cancel.ThrowIfCancellationRequested();
                int pos=(int)stream.Position;uint id=r.ReadUInt32();stream.Position+=24;
                Need(states.TryAdd((rootStart+i*56,id),pos));
            }
            Need(stream.Position==next);
            foreach(var e in entries)
            {
                cancel.ThrowIfCancellationRequested();
                Need(states.TryGetValue((e.root,e.state),out int pos));
                if(!navigation.TryGetValue(e.target,out var refs))navigation.Add(e.target,refs=new());
                refs.Add(new(e.root,pos,e.target));
            }
            // Sort and deduplicate once per target, not once per matching definition.
            foreach(int target in navigation.Keys.ToArray())
            {
                cancel.ThrowIfCancellationRequested();
                navigation[target]=navigation[target].Distinct().OrderBy(v=>v.rootPosition).ThenBy(v=>v.statePosition).ToList();
            }
        }
        stream.Position=graph;
        var objects=new Dictionary<int,int>();
        var labels=new Dictionary<int,((int key,int label) key,int modulePosition,string module,string label)>();
        var definitions=new List<Definition>();
        var parentArrays=new Dictionary<int,List<int>>();
        var indexedMenuParents=new Dictionary<int,HashSet<(int owner,int type)>>();
        int menuParentEdges=0;
        int parentEdges=0;
        var arrayRefs=new BitArray((limit-graph)/4);
        var emptyExtensions=new BitArray(arrayRefs.Length);int extensionCount=0;
        int outstanding=0;
        void MarkArray(int p) {int i=(p-graph)/4;if(!arrayRefs[i]){arrayRefs[i]=true;outstanding++;}}
        void ResolveArray(int p) {int i=(p-graph)/4;if(arrayRefs[i]){arrayRefs[i]=false;outstanding--;}}
        var typedRefs=new List<(int offset,int type)>();
        int fields=0,marker;
        int[] labelTags=[3,5,5,5],definitionTags=[5,6,6,3,6,5,5,5];
        var tags=new int[24];var values=new double[24];
        var familyChoices=new Dictionary<int,(int kind,int label)>();
        var moduleNodes=new Dictionary<int,int>();
        var choiceArrays=new Dictionary<int,List<int>>();
        var indexedNodeArrays=new Dictionary<int,List<int>>();
        int familyMembers=0;bool familyTruncated=false;
        var selectionOwners=new Dictionary<int,List<(string kind,int position)>>();
        var selectionSources=new List<SelectionSource>();
        int retainedOwners=0;bool selectionTruncated=false;
        void RetainSelection(string kind,int position,int condition,int[] arrayPositions)
        {
            if(selectionSources.Count>=4096){selectionTruncated=true;return;}
            selectionSources.Add(new(kind,position,condition,arrayPositions,[]));
        }
        while(true)
        {
            cancel.ThrowIfCancellationRequested();
            int at=(int)stream.Position;marker=U32(limit);if(marker==6)break;
            Need(marker is >=16000 and <=50000000&&objects.Count<MaxRecords);
            objects.Add(at,marker);pendingNavigation.Remove(at);U32(limit);int n=U32(limit);
            Need(n<=24&&fields<=50_000_000-n);fields+=n;
            for(int i=0;i<n;i++)
            {
                int tag=tags[i]=U32(limit);double d=values[i]=Number(limit);
                if(tag==6||(tag==5&&d!=0&&!Exact(d,english)))MarkArray(Pointer(d));
                else if(tag>6){Need(tag>=16000&&tag<=50000000&&typedRefs.Count<MaxTargets);typedRefs.Add((Pointer(d),tag));}
            }
            if(marker==16924&&n==4&&tags.AsSpan(0,4).SequenceEqual(labelTags)&&Exact(values[1],keys))
            {
                string? m=Label(values[2]),l=Label(values[3]);
                if(m!=null&&l!=null&&((m=="Engine Control Module"&&EcmLabels.Contains(l))||
                    (HvacModules.Contains(m)&&HvacLabels.Contains(l))))
                {Need(labels.Count<MaxTargets);labels.Add(at,(((int)values[1],(int)values[3]),(int)values[2],m,l));}
            }
            // Validate the observed 2026 extension before filtering module/label matches.
            if(marker==17297&&n==9&&tags.AsSpan(0,8).SequenceEqual(definitionTags))
            {
                Need(tags[8]==6);int bit=(Pointer(values[8])-graph)/4;
                if(!emptyExtensions[bit]){emptyExtensions[bit]=true;extensionCount++;}
            }
            if(marker==17297&&(n==8||(n==9&&tags[8]==6))&&
                tags.AsSpan(0,8).SequenceEqual(definitionTags)&&Exact(values[0],keys)&&
                Label(values[5]) is string label&&(EcmLabels.Contains(label)||HvacLabels.Contains(label)))
            {
                Need(definitions.Count<MaxTargets);
                definitions.Add(new(at,((int)values[0],(int)values[5]),Pointer(values[1]),Pointer(values[2]),Pointer(values[4]),
                    n==9?Pointer(values[8]):null));
            }
            if(navigationIndexed&&n==3&&tags[0]==3&&tags[1]==5&&tags[2]==6)
            {
                int kind=FamilyKind(Label(values[1]));
                if(marker==17157&&kind!=0){Need(familyChoices.Count<100_000);familyChoices.Add(at,(kind,(int)values[1]));}
                if(marker==17160&&Label(values[1])=="Module Data Node"){Need(moduleNodes.Count<100_000);moduleNodes.Add(at,Pointer(values[2]));}
            }
            if(marker==17157&&n==3&&tags[0]==3&&tags[1]==5&&tags[2]==6&&Label(values[1]) is T43Choice or FpcmChoice)
            {
                if(retainedOwners>=4096)selectionTruncated=true;
                else
                {
                    int array=Pointer(values[2]);
                    if(!selectionOwners.TryGetValue(array,out var owners))selectionOwners.Add(array,owners=new());
                    owners.Add((Label(values[1])==T43Choice?"LFX_T43":"LFX_FPCM",at));retainedOwners++;
                }
            }
            if(marker==17423&&n==4&&tags[0]==3&&tags[1]==5&&tags[2]==6&&tags[3]==6&&Label(values[1])==ZetaRule)
                RetainSelection("ZETA_E39",at,(int)values[1],[Pointer(values[2]),Pointer(values[3])]);
            if((marker is 17355 or 16982 or 17319 or 10601131)&&navigation.ContainsKey(at))
                for(int i=0;i<n;i++)if(tags[i]==6)
                {
                    int array=Pointer(values[i]);
                    if(!indexedMenuParents.TryGetValue(array,out var owners))indexedMenuParents.Add(array,owners=new());
                    if(owners.Add((at,marker)))Need(++menuParentEdges<=500_000);
                }
            if(marker==16982)for(int i=0;i<n;i++)if(tags[i]==6)
            {
                Need(++parentEdges<=500_000);int p=Pointer(values[i]);
                if(!parentArrays.TryGetValue(p,out var parents))parentArrays.Add(p,parents=new());
                parents.Add(at);
            }
        }
        Need(objects.Count>0);
        foreach(var reference in typedRefs)Need(objects.TryGetValue(reference.offset,out int type)&&type==reference.type);
        var targetKeys=labels.Values.Select(v=>v.key).ToHashSet();
        definitions.RemoveAll(d=>!targetKeys.Contains(d.key));
        var needed=definitions.SelectMany(d=>new[]{d.numeric,d.a,d.b,d.extension??d.numeric}).ToHashSet();
        var arrays=new Dictionary<int,(int type,int count,int? member)>();
        var controlled=new Dictionary<((int key,int label) key,int modulePosition,string module,string label),HashSet<int>>();
        int controlLinks=0;
        var menuEdges=new Dictionary<((int key,int label) key,int modulePosition,string module,string label),HashSet<MenuEdge>>();
        int retainedMenuEdges=0;bool menuTruncated=false;
        int arrayCount=0,arrayValues=0,mismatches=0;
        while(true)
        {
            cancel.ThrowIfCancellationRequested();
            int at=(int)stream.Position-4;
            Need(marker==6&&++arrayCount<=MaxRecords);ResolveArray(at);pendingNavigation.Remove(at);
            U32(limit);int type=U32(limit),n=U32(limit);
            Need((type is 1 or 3 or 4 or 5||type is >=16000 and <=50000000)&&n<=100_000&&arrayValues<=50_000_000-n);
            int extensionBit=(at-graph)/4;
            if(emptyExtensions[extensionBit]){Need(type==5&&n==0);emptyExtensions[extensionBit]=false;extensionCount--;}
            arrayValues+=n;int? member=null;
            var rulePositions=new HashSet<int>();
            bool ecuIndexedArray=type==17160&&navigation.TryGetValue(at,out var nodeRefs)&&nodeRefs.Any(v=>ecuRoots.Contains(v.rootPosition));
            void RetainFamilyMember(Dictionary<int,List<int>> map,int memberPosition)
            {
                if(familyMembers>=1_000_000){familyTruncated=true;return;}
                if(!map.TryGetValue(at,out var list))map.Add(at,list=new());
                list.Add(memberPosition);familyMembers++;
            }
            for(int i=0;i<n;i++)
            {
                double d=Number(limit);
                if(type==5)
                {
                    Need(d==0||Exact(d,english));
                    if(selectionOwners.ContainsKey(at)&&Label(d)==LfxRule)
                    {
                        if(rulePositions.Count<128)rulePositions.Add((int)d);
                        else if(!rulePositions.Contains((int)d))selectionTruncated=true;
                    }
                }
                else if(type>=16000)
                {
                    int p=Pointer(d);Need(objects.TryGetValue(p,out int actual));
                    if(actual!=type)mismatches++;
                    else
                    {
                        if(n==1)member=p;
                        if(type==17157&&familyChoices.ContainsKey(p))RetainFamilyMember(choiceArrays,p);
                        if(ecuIndexedArray&&moduleNodes.ContainsKey(p))RetainFamilyMember(indexedNodeArrays,p);
                        if(type==16924&&labels.TryGetValue(p,out var binding)&&targetKeys.Contains(binding.key)&&
                            (navigation.ContainsKey(at)||indexedMenuParents.ContainsKey(at)))
                        {
                            if(!menuEdges.TryGetValue(binding,out var edges))
                            {
                                if(retainedMenuEdges>=100_000){menuTruncated=true;goto SkipMenu;}
                                menuEdges.Add(binding,edges=new());
                            }
                            void Retain(MenuEdge edge)
                            {
                                if(edges.Contains(edge))return;
                                if(edges.Count>=128||retainedMenuEdges>=100_000){menuTruncated=true;return;}
                                edges.Add(edge);retainedMenuEdges++;
                            }
                            if(navigation.ContainsKey(at))Retain(new(at,at,p,null));
                            if(indexedMenuParents.TryGetValue(at,out var owners))
                                foreach(var owner in owners)
                                {
                                    if(edges.Count>=128||retainedMenuEdges>=100_000){menuTruncated=true;break;}
                                    Retain(new(owner.owner,at,p,owner.type));
                                }
                        }
                        SkipMenu:
                        if(type==16924&&parentArrays.TryGetValue(at,out var parents)&&labels.TryGetValue(p,out var l))
                        {
                            if(!controlled.TryGetValue(l,out var positions))controlled.Add(l,positions=new());
                            foreach(int parent in parents)if(positions.Add(parent))Need(++controlLinks<=500_000);
                        }
                    }
                }
            }
            if(rulePositions.Count>0&&selectionOwners.TryGetValue(at,out var selectionGroup))
                foreach(var owner in selectionGroup)
                    foreach(int rule in rulePositions.Order())
                    {
                        if(selectionSources.Count>=4096){selectionTruncated=true;break;}
                        RetainSelection(owner.kind,owner.position,rule,[at]);
                    }
            if(needed.Contains(at))arrays.Add(at,(type,n,member));
            if(stream.Position==limit)break;
            marker=U32(limit);
        }
        Need(outstanding==0&&extensionCount==0&&pendingNavigation.Count==0);
        double[]? Numeric(int address)
        {
            if(!arrays.TryGetValue(address,out var a)||a.type!=17283||a.count!=1||a.member==null)return null;
            stream.Position=a.member.Value;Need(U32(limit)==17283);U32(limit);if(U32(limit)!=8)return null;
            var result=new double[7];for(int i=0;i<7;i++){if(U32(limit)!=3)return null;result[i]=Number(limit);}
            return U32(limit)==5?result:null;
        }
        int? Conversion(int address)
        {
            if(!arrays.TryGetValue(address,out var a)||a.type!=17276||a.count>1)return null;
            if(a.count==0)return 0;if(a.member==null)return null;
            stream.Position=a.member.Value;Need(U32(limit)==17276);U32(limit);if(U32(limit)!=8)return null;
            foreach(int tag in new[]{2,5,4,4,5,5,6,6}){if(U32(limit)!=tag)return null;Number(limit);}
            return 1;
        }
        ObjectCandidate ScalarsAt(int position,int expectedType)
        {
            stream.Position=position;Need(U32(limit)==expectedType);U32(limit);int n=U32(limit);Need(n<=24);
            var result=new List<ScalarField>();
            for(int i=0;i<n;i++){int tag=U32(limit);double value=Number(limit);
                if(tag<=4)result.Add(new(i,tag,value));}
            return new(position,result.ToArray());
        }
        ObjectCandidate? ConversionObject(int address,int? count)
        {
            if(count!=1||!arrays.TryGetValue(address,out var a)||a.member==null)return null;
            return ScalarsAt(a.member.Value,17276);
        }
        // Re-read only emitted keys from their validated English string offsets.
        string DefinitionKeyAt(int position)
        {
            Need(keys.Contains(position));stream.Position=position;
            Need(U32(end)==1&&U16(end)<=1);
            int n=0,c;
            while((c=U16(end))!=0){Need(c<=127&&n<64);chars[n++]=(char)c;}
            string value=new(chars,0,n);Need(KeyPattern.IsMatch(value));return value;
        }
        // Preserve exact 16924 objects for later navigation joins, not merely their strings.
        var modules=labels.GroupBy(v=>v.Value).ToLookup(g=>g.Key.key);
        var rows=new List<Row>();int unresolved=0;bool truncated=menuTruncated||directoryTruncated;int emittedParents=0,emittedModuleObjects=0,emittedNavigation=0,emittedMenuPaths=0,emittedDefinitionRefs=0;
        foreach(var d in definitions)
        {
            if(d.extension is int e)Need(arrays.TryGetValue(e,out var ext)&&ext.type==5&&ext.count==0);
            var numeric=Numeric(d.numeric);
            if(numeric==null){unresolved++;continue;}
            var conversion=new int?[]{Conversion(d.a),Conversion(d.b)};
            foreach(var moduleObjects in modules[d.key].OrderBy(g=>g.Key.modulePosition))
            {
                if(rows.Count>=2048){truncated=true;break;}
                var l=moduleObjects.Key;
                int objectCount=Math.Min(moduleObjects.Count(),Math.Min(128,4096-emittedModuleObjects));
                if(objectCount<moduleObjects.Count())truncated=true;
                int[] labelPositions=moduleObjects.Select(v=>v.Key).Order().Take(objectCount).ToArray();
                emittedModuleObjects+=objectCount;
                var navRows=new List<NavigationReference>();
                foreach(int target in labelPositions)
                {
                    if(!navigation.TryGetValue(target,out var refs))continue;
                    foreach(var reference in refs)
                    {
                        if(navRows.Count>=128||emittedNavigation>=4096){truncated=true;break;}
                        navRows.Add(reference);emittedNavigation++;
                    }
                }
                var paths=new List<MenuPath>();
                if(menuEdges.TryGetValue(l,out var menu))
                    foreach(var edge in menu.OrderBy(e=>e.target).ThenBy(e=>e.array).ThenBy(e=>e.row))
                    {
                        cancel.ThrowIfCancellationRequested();
                        foreach(var reference in navigation[edge.target])
                        {
                            if(paths.Count>=128||emittedMenuPaths>=4096){truncated=true;break;}
                            paths.Add(new(reference,edge.array,edge.row,edge.parentType));emittedMenuPaths++;
                        }
                    }
                var parents=controlled.TryGetValue(l,out var positions)?positions.Order().ToArray():Array.Empty<int>();
                // Bound output independently of archive graph size; preserve a visible truncation flag.
                int count=Math.Min(parents.Length,Math.Min(256,4096-emittedParents));
                if(count<parents.Length)truncated=true;
                emittedParents+=count;
                var definitionRefs=new List<NavigationReference>();
                foreach(int target in new[]{d.position,d.numeric,arrays[d.numeric].member!.Value,d.a,d.b}.Distinct())
                {
                    if(!navigation.TryGetValue(target,out var matches))continue;
                    foreach(var reference in matches)
                    {
                        if(definitionRefs.Count>=128||emittedDefinitionRefs>=4096){truncated=true;break;}
                        definitionRefs.Add(reference);emittedDefinitionRefs++;
                    }
                }
                rows.Add(new(d.position,d.key.key,d.key.label,l.modulePosition,d.numeric,arrays[d.numeric].member!.Value,
                    [d.a,d.b],DefinitionKeyAt(d.key.key),l.module,l.label,labelPositions,parents.Length>0,numeric,conversion,
                    [ConversionObject(d.a,conversion[0]),ConversionObject(d.b,conversion[1])],
                    parents.Take(count).Select(p=>ScalarsAt(p,16982)).ToArray(),navRows.ToArray(),paths.ToArray(),definitionRefs.ToArray(),[],[]));
            }
        }
        var familySources=new List<FamilySource>();
        int familyVisits=0;
        foreach(var target in indexedNodeArrays.OrderBy(v=>v.Key))
        {
            var refs=navigation[target.Key].Where(v=>ecuRoots.Contains(v.rootPosition)).ToArray();
            foreach(int node in target.Value.Distinct().Order())
            {
                cancel.ThrowIfCancellationRequested();
                if(!choiceArrays.TryGetValue(moduleNodes[node],out var choices))continue;
                foreach(int choice in choices.Distinct().Order())
                {
                    if(++familyVisits>1_000_000){familyTruncated=true;break;}
                    var data=familyChoices[choice];
                    foreach(var reference in refs)
                    {
                        if(familySources.Count>=4096){familyTruncated=true;break;}
                        familySources.Add(new(reference,node,moduleNodes[node],choice,data.label,data.kind==1?"E39":"E39A"));
                    }
                    if(familySources.Count>=4096)break;
                }
                if(familyVisits>1_000_000||familySources.Count>=4096)break;
            }
            if(familyVisits>1_000_000||familySources.Count>=4096){familyTruncated=true;break;}
        }
        int selectionRefs=0;
        for(int i=0;i<selectionSources.Count;i++)
        {
            cancel.ThrowIfCancellationRequested();
            var source=selectionSources[i];var refs=new List<NavigationReference>();
            foreach(int target in new[]{source.objectPosition}.Concat(source.arrayPositions).Distinct())
            {
                if(!navigation.TryGetValue(target,out var matches))continue;
                foreach(var reference in matches)
                {
                    if(refs.Count>=128||selectionRefs>=4096){selectionTruncated=true;break;}
                    refs.Add(reference);selectionRefs++;
                }
            }
            selectionSources[i]=source with{navigationReferences=refs.ToArray()};
        }
        // Same state means documentary co-occurrence only, not applicability.
        // Shared definitions are deliberately excluded from this module-level join.
        var familyByState=familySources.Select((source,index)=>(source.reference,index))
            .ToLookup(v=>(v.reference.rootPosition,v.reference.statePosition),v=>v.index);
        var selectionByState=selectionSources.SelectMany((source,index)=>source.navigationReferences.Select(reference=>(reference,index)))
            .ToLookup(v=>(v.reference.rootPosition,v.reference.statePosition),v=>v.index);
        int emittedFamilyJoins=0,emittedSelectionJoins=0;
        for(int i=0;i<rows.Count;i++)
        {
            cancel.ThrowIfCancellationRequested();
            var row=rows[i];
            var statesForRow=row.moduleNavigationReferences.Concat(row.menuNavigationPaths.Select(p=>p.reference))
                .Select(v=>(v.rootPosition,v.statePosition)).Distinct().OrderBy(v=>v.rootPosition).ThenBy(v=>v.statePosition);
            var familyIndices=new HashSet<int>();var selectionIndices=new HashSet<int>();
            void Join(IEnumerable<int> candidates,HashSet<int> retained,ref int emitted)
            {
                foreach(int index in candidates)
                {
                    if(retained.Contains(index))continue;
                    if(retained.Count>=128||emitted>=4096){truncated=true;break;}
                    retained.Add(index);emitted++;
                }
            }
            foreach(var state in statesForRow)
            {
                Join(familyByState[state],familyIndices,ref emittedFamilyJoins);
                Join(selectionByState[state],selectionIndices,ref emittedSelectionJoins);
            }
            rows[i]=row with{sharedFamilySourceIndices=familyIndices.Order().ToArray(),sharedSelectionSourceIndices=selectionIndices.Order().ToArray()};
        }
        return new(sourceHash,stream.Length,groups,objects.Count,arrayCount,definitions.Count,unresolved,mismatches,navigationIndexed,truncated||selectionTruncated||familyTruncated,selectedDirectoryRows.Select(v=>new DirectoryRow(v.Key,v.Value.label,v.Value.child,v.Value.entries.ToArray())).ToArray(),vehicleChoices.ToArray(),selectionSources.ToArray(),familySources.ToArray(),rows.ToArray());
    }
    // Inspect just the one bounded VAT member. The archive is not unpacked
    // into a directory; the private temporary backing file has no archive name
    // and is deleted on close. No claim is made about unrelated member CRCs.
    private static readonly uint[] CrcTable=Enumerable.Range(0,256).Select(i=>{
        uint value=(uint)i;
        for(int bit=0;bit<8;bit++)value=(value>>1)^((value&1)!=0?0xEDB88320u:0);
        return value;
    }).ToArray();
    private static Report InspectInput(Stream input,CancellationToken cancel=default)
    {
        Need(input.Length>=4&&input.Length<=MaxFile);
        using var header=new BinaryReader(input,Encoding.UTF8,true);
        uint magic=header.ReadUInt32();input.Position=0;
        if(magic!=0x04034B50)return Inspect(input,cancel);
        using var zip=new ZipArchive(input,ZipArchiveMode.Read,true);
        Need(zip.Entries.Count is >=1 and <=16);
        var matches=zip.Entries.Where(e=>e.FullName=="BinaryFile/vatbin.bin").ToArray();
        Need(matches.Length==1);
        var entry=matches[0];
        Need(entry.Length>=84&&entry.Length<=MaxFile&&entry.CompressedLength>0&&entry.CompressedLength<=input.Length);
        string temp=Path.Combine(Path.GetTempPath(),"camarodiag-vat-"+Guid.NewGuid().ToString("N")+".tmp");
        using var backing=new FileStream(temp,FileMode.CreateNew,FileAccess.ReadWrite,FileShare.None,65536,
            FileOptions.DeleteOnClose);
        using var member=entry.Open();
        byte[] buffer=new byte[65536];
        try
        {
            long length=0;int got;uint crc=uint.MaxValue;
            while((got=member.Read(buffer))!=0)
            {
                cancel.ThrowIfCancellationRequested();
                Need(got<=entry.Length-length);backing.Write(buffer,0,got);length+=got;
                for(int i=0;i<got;i++)crc=CrcTable[(int)((crc^buffer[i])&255)]^(crc>>8);
            }
            Need(length==entry.Length&&(crc^uint.MaxValue)==entry.Crc32);
            backing.Position=0;return Inspect(backing,cancel);
        }
        finally {Array.Clear(buffer);}
    }
    internal static void SelfTest()
    {
        byte[] Fixture(bool otherLabel=false,bool wrongNumericType=false,bool duplicateModule=false,bool withNavigation=false,bool badNavigation=false,int extension=0,bool indirectNavigation=false,bool selection=false,int family=0,bool separateFamilyState=false,bool definitionNavigation=false)
        {
            using var stream=new MemoryStream();
            using var w=new BinaryWriter(stream,Encoding.Unicode,true);
            stream.SetLength(84);stream.Position=84;
            int Text(string t){int p=(int)stream.Position;w.Write(1);w.Write((ushort)0);
                foreach(char c in t)w.Write((ushort)c);w.Write((ushort)0);return p;}
            int key=Text("100_200"),module=Text("HVAC Control Module"),
                label=Text("Mode Door Position"),other=Text("Mode Door Motor Command");
            int secondModule=duplicateModule?Text("HVAC Control Module"):module;
            int vehicle=withNavigation?Text("2012 Chevrolet Camaro (Global)"):0;
            int engineQuestion=withNavigation?Text("Engine Identifier"):0,lfx=withNavigation?Text("3.6L (LFX)"):0,unrelated=withNavigation?Text("6.2L (LS3)"):0;
            int rule=selection?Text(LfxRule):0,zeta=selection?Text(ZetaRule):0,t43=selection?Text(T43Choice):0;
            int ecuRoot=family!=0?Text("Navigation ECU ID/fixture"):0,nodeLabel=family!=0?Text("Module Data Node"):0;
            int e39=family!=0?Text(family==1?"Engine Control Module$E39 - 6cyl":"Engine Control Module$E390"):0,
                e39a=family!=0?Text(family==1?"Engine Control Module$E39A - 6cyl":"Engine Control Module$E39AX"):0;
            int end=(int)stream.Position;
            int rootStart=0;
            if(withNavigation)
            {
                int recordStart=end+44,property=recordStart+176,child=property+8,index=child+32;
                rootStart=index+(indirectNavigation?60:36)+(selection?12:0)+(family!=0?12:0)+(definitionNavigation?12:0);int target=rootStart+56+(separateFamilyState?56:28);
                int[] directory=new int[11];directory[0]=unchecked((int)0xFFFFFFFFu);directory[5]=index;directory[9]=property;directory[10]=child;
                foreach(int value in directory)w.Write(value);
                void DirectoryRecord(int name,int group){w.Write(0);w.Write(name);for(int i=0;i<8;i++)w.Write(0);w.Write(group);}
                DirectoryRecord(vehicle,child);DirectoryRecord(0,child+16);DirectoryRecord(lfx,0);DirectoryRecord(unrelated,0);
                w.Write(0);w.Write(0); // opaque properties
                w.Write(0);w.Write(0);w.Write(1);w.Write(recordStart+44);
                w.Write(engineQuestion);w.Write(0);w.Write(1);w.Write(recordStart+88);
                w.Write(0);w.Write(0);w.Write(recordStart);
                for(int i=0;i<2;i++){w.Write(rootStart);w.Write(7);w.Write(target+(badNavigation?4:0));}
                if(indirectNavigation)
                {
                    w.Write(rootStart);w.Write(7);w.Write(target+276+(extension!=0?12:0));
                    w.Write(rootStart);w.Write(7);w.Write(target+356+(duplicateModule?60:0)+(extension!=0?12:0));
                }
                if(selection){w.Write(rootStart);w.Write(7);w.Write(target+300+(duplicateModule?60:0)+(extension!=0?12:0));}
                if(definitionNavigation){w.Write(rootStart);w.Write(7);w.Write(target+60);}
                if(family!=0){w.Write(rootStart);w.Write(separateFamilyState?8:7);w.Write(target+300+(duplicateModule?60:0)+(extension!=0?12:0)+(selection?108:0)+144+80+(extension==0?0:extension==3?24:16)+(selection?24:0)+32);}
                w.Write(0);w.Write(family!=0?ecuRoot:module);for(int i=0;i<4;i++)w.Write(0);
                w.Write(separateFamilyState?2:1);w.Write(rootStart+56);for(int i=0;i<6;i++)w.Write(0);
                w.Write(7);for(int i=0;i<6;i++)w.Write(0);
                if(separateFamilyState){w.Write(8);for(int i=0;i<6;i++)w.Write(0);}
                Need(stream.Position==target);
            }
            else while(stream.Position%4!=0)w.Write((byte)0);
            int graph=(int)stream.Position,arrays=graph+300+(duplicateModule?60:0)+(extension!=0?12:0)+(selection?108:0)+(family!=0?144:0);
            void Field(int tag,double v){w.Write(tag);w.Write(v);}
            void Obj(int type,int id,int count){w.Write(type);w.Write(id);w.Write(count);}
            void Arr(int type,int count){w.Write(6);w.Write(1);w.Write(type);w.Write(count);}
            Obj(16924,1,4);Field(3,1);Field(5,key);Field(5,module);Field(5,label);
            Obj(17297,2,extension==0?8:9);Field(5,key);Field(6,arrays);Field(6,arrays+24);
            Field(3,1);Field(6,arrays+40);Field(5,otherLabel?other:label);Field(5,0);Field(5,0);
            if(extension!=0)Field(extension==4?3:6,arrays+80);
            Obj(17283,3,8);foreach(int v in new[]{9,8355,1,0,2,3,4})Field(3,v);Field(5,0);
            Obj(16982,4,1);Field(6,arrays+56);
            if(duplicateModule){Obj(16924,5,4);Field(3,1);Field(5,key);Field(5,secondModule);Field(5,label);}
            int ruleArray=arrays+80+(extension==0?0:extension==3?24:16);
            if(selection){Obj(17157,6,3);Field(3,0);Field(5,t43);Field(6,ruleArray);Obj(17423,7,4);Field(3,0);Field(5,zeta);Field(6,ruleArray);Field(6,arrays+24);}
            int familyObject=arrays-144,familyArray=ruleArray+(selection?24:0);
            if(family!=0){Obj(17157,8,3);Field(3,0);Field(5,e39);Field(6,arrays+24);Obj(17157,9,3);Field(3,0);Field(5,e39a);Field(6,arrays+24);Obj(17160,10,3);Field(3,0);Field(5,nodeLabel);Field(6,familyArray);}
            Arr(17283,1);w.Write((double)(wrongNumericType?graph:graph+168+(extension!=0?12:0)));
            Arr(17276,0);Arr(17276,0);Arr(16924,1);w.Write((double)graph);
            if(extension!=0){Arr(extension==2?3:5,extension==3?1:0);if(extension==3)w.Write(0.0);}
            if(selection){Need(stream.Position==ruleArray);Arr(5,1);w.Write((double)rule);}
            if(family!=0){Need(stream.Position==familyArray);Arr(17157,2);w.Write((double)familyObject);w.Write((double)(familyObject+48));Arr(17160,1);w.Write((double)(familyObject+96));}
            int limit=(int)stream.Position;
            stream.Position=0;uint[] h=new uint[21];
            h[0]=0x4FF;h[2]=(uint)(limit-20);h[4]=2;h[6]=15;h[7]=96;h[8]=(duplicateModule?5u:4u)+(withNavigation?4u:0u)+(selection?3u:0u)+(family!=0?4u:0u);
            h[9]=84;h[10]=(uint)end;h[11]=withNavigation?1u:0u;h[12]=(uint)rootStart;h[13]=(uint)graph;h[15]=(uint)limit;
            foreach(uint v in h)w.Write(v);w.Flush();return stream.ToArray();
        }
        var good=Fixture();
        using var input=new MemoryStream(good);
        var report=InspectInput(input);
        Need(report.sourceVatBytes==good.Length&&report.sourceVatSha256==Convert.ToHexString(SHA256.HashData(good)).ToLowerInvariant());
        Need(report.rows.Length==1&&report.rows[0].keyStringPosition==84&&report.rows[0].definitionKey=="100_200"&&
            report.rows[0].numericObjectPosition==report.rows[0].definitionPosition+108&&
            report.rows[0].conversionArrayPositions[0]==report.rows[0].numericArrayPosition+24);
        Need(report.rows.Length==1&&report.rows[0].linkedControlParent&&report.rows[0].numericFields[1]==8355
            &&report.rows[0].conversionArrayCounts.SequenceEqual(new int?[]{0,0})&&report.rows[0].controlParents.Length==1&&!report.permitsTransmission);
        using var valid2026=new MemoryStream(Fixture(extension:1));
        Need(InspectInput(valid2026).rows.Length==1);
        using var unmatched2026=new MemoryStream(Fixture(otherLabel:true,extension:1));
        Need(InspectInput(unmatched2026).rows.Length==0);
        foreach(int variant in new[]{2,3,4})foreach(bool unmatched in new[]{false,true})
        {
            using var invalid=new MemoryStream(Fixture(otherLabel:unmatched,extension:variant));
            bool refused=false;try{InspectInput(invalid);}catch(InvalidDataException){refused=true;}Need(refused);
        }
        using var mismatch=new MemoryStream(Fixture(otherLabel:true));
        Need(InspectInput(mismatch).rows.Length==0);
        using var wrongType=new MemoryStream(Fixture(wrongNumericType:true));
        var wrong=InspectInput(wrongType);Need(wrong.unresolvedDefinitions==1&&wrong.typedArrayMismatches==1&&wrong.rows.Length==0);
        using var shared=new MemoryStream(Fixture(duplicateModule:true));
        var distinct=InspectInput(shared).rows.OrderBy(r=>r.moduleStringPosition).ToArray();
        Need(distinct.Length==2&&distinct[0].moduleLabelObjectPositions.Length==1&&distinct[1].moduleLabelObjectPositions.Length==1&&
            distinct[1].moduleLabelObjectPositions[0]==distinct[0].moduleLabelObjectPositions[0]+300);
        Need(distinct.Length==2&&distinct[0].module==distinct[1].module&&distinct[0].moduleStringPosition!=distinct[1].moduleStringPosition&&
            distinct[0].linkedControlParent&&!distinct[1].linkedControlParent&&distinct[1].controlParents.Length==0);
        using var nav=new MemoryStream(Fixture(duplicateModule:true,withNavigation:true));
        var navReport=InspectInput(nav);var navModules=navReport.rows.OrderBy(row=>row.moduleStringPosition).ToArray();
        Need(navReport.directoryRows.Length==3&&navReport.directoryRows[0].label=="2012 Chevrolet Camaro (Global)"&&
            navReport.directoryRows[0].indexPositions.Length==1&&navReport.directoryRows[0].childGroupPosition!=null);
        Need(navReport.vehicleChoices.Length==1&&navReport.vehicleChoices[0].choice=="3.6L (LFX)"&&
            navReport.vehicleChoices[0].vehicleRowPosition==navReport.directoryRows[0].rowPosition);
        Need(navReport.navigationIndexed&&navModules.Length==2&&navModules[0].moduleNavigationReferences.Length==1&&
            navModules[0].moduleNavigationReferences[0].targetPosition==navModules[0].moduleLabelObjectPositions[0]&&
            navModules[1].moduleNavigationReferences.Length==0);
        using var indirect=new MemoryStream(Fixture(duplicateModule:true,withNavigation:true,indirectNavigation:true));
        var indirectRows=InspectInput(indirect).rows.OrderBy(row=>row.moduleStringPosition).ToArray();
        Need(indirectRows.Length==2&&indirectRows[0].menuNavigationPaths.Length==2&&indirectRows[1].menuNavigationPaths.Length==0);
        var directArray=indirectRows[0].menuNavigationPaths.Single(p=>p.parentType==null);
        var viaParent=indirectRows[0].menuNavigationPaths.Single(p=>p.parentType==16982);
        Need(directArray.reference.targetPosition==directArray.arrayPosition&&viaParent.reference.targetPosition==indirectRows[0].controlParents[0].position&&
            viaParent.arrayPosition==directArray.arrayPosition&&viaParent.labelRowPosition==indirectRows[0].moduleLabelObjectPositions[0]);
        using var selected=new MemoryStream(Fixture(withNavigation:true,selection:true));
        var sources=InspectInput(selected).selectionSources;
        Need(sources.Length==2&&sources.Single(s=>s.kind=="LFX_T43").navigationReferences.Length==1&&
            sources.Single(s=>s.kind=="ZETA_E39").navigationReferences.Length==0&&
            sources.Single(s=>s.kind=="LFX_T43").arrayPositions.Length==1);
        using var familyFixture=new MemoryStream(Fixture(withNavigation:true,family:1));
        var families=InspectInput(familyFixture).familySources;
        Need(families.Length==2&&families.Select(v=>v.family).SequenceEqual(new[]{"E39","E39A"})&&families[0].reference==families[1].reference&&families[0].choiceObjectPosition!=families[1].choiceObjectPosition);
        using var joined=new MemoryStream(Fixture(duplicateModule:true,withNavigation:true,selection:true,family:1,definitionNavigation:true));
        var joinedReport=InspectInput(joined);var joinedRows=joinedReport.rows.OrderBy(row=>row.moduleStringPosition).ToArray();
        Need(joinedRows.Length==2&&joinedRows[0].sharedFamilySourceIndices.SequenceEqual(new[]{0,1})&&
            joinedRows[0].sharedSelectionSourceIndices.Length==1&&joinedReport.selectionSources[joinedRows[0].sharedSelectionSourceIndices[0]].kind=="LFX_T43"&&
            joinedRows[1].sharedFamilySourceIndices.Length==0&&joinedRows[1].sharedSelectionSourceIndices.Length==0&&
            joinedRows.All(row=>row.definitionNavigationReferences.Length==1));
        using var separateState=new MemoryStream(Fixture(withNavigation:true,family:1,separateFamilyState:true));
        var separateReport=InspectInput(separateState);
        Need(separateReport.familySources.Length==2&&separateReport.rows[0].sharedFamilySourceIndices.Length==0);
        using var decoyFamily=new MemoryStream(Fixture(withNavigation:true,family:2));
        Need(InspectInput(decoyFamily).familySources.Length==0);
        using var badNav=new MemoryStream(Fixture(withNavigation:true,badNavigation:true));
        bool invalidNav=false;try{InspectInput(badNav);}catch(InvalidDataException){invalidNav=true;}Need(invalidNav);
        using var zipBytes=new MemoryStream();
        using(var archive=new ZipArchive(zipBytes,ZipArchiveMode.Create,true))
        {
            using var entry=archive.CreateEntry("BinaryFile/vatbin.bin").Open();entry.Write(good);
        }
        zipBytes.Position=0;var zipped=InspectInput(zipBytes);
        Need(zipped.rows.Length==1&&zipped.rows[0].definitionKey==report.rows[0].definitionKey&&zipped.sourceVatSha256==report.sourceVatSha256&&zipped.sourceVatBytes==report.sourceVatBytes);
    }
    private static string HashStream(Stream input,CancellationToken cancel)
    {
        using var hash=IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
        byte[] buffer=new byte[65536];
        try
        {
            int read;
            while((read=input.Read(buffer))>0)
            {
                cancel.ThrowIfCancellationRequested();
                hash.AppendData(buffer,0,read);
            }
            cancel.ThrowIfCancellationRequested();
            return Convert.ToHexString(hash.GetHashAndReset()).ToLowerInvariant();
        }
        finally { CryptographicOperations.ZeroMemory(buffer); }
    }

    internal static string InspectLocalFile(string path,CancellationToken cancel=default)
    {
        cancel.ThrowIfCancellationRequested();
        using var input=new FileStream(path,FileMode.Open,FileAccess.Read,FileShare.Read,65536);
        var report=InspectInput(input,cancel);
        cancel.ThrowIfCancellationRequested();
        var output=JsonSerializer.Serialize(report,new JsonSerializerOptions{WriteIndented=true});
        cancel.ThrowIfCancellationRequested();
        return output;
    }

    internal static int Run(string[] args)
    {
        if(args.Length!=2||args[0]!=Command||string.IsNullOrWhiteSpace(args[1])||args[1].StartsWith('-'))
        {Console.Error.WriteLine("Usage: "+Command+" vatbin.bin | deliverable.zip");return 2;}
        try
        {
            Console.WriteLine(InspectLocalFile(args[1]));return 0;
        }
        catch(Exception e) when(e is IOException or InvalidDataException or ArgumentException or OverflowException or UnauthorizedAccessException)
        {Console.Error.WriteLine("VAT numeric inspection failed; no partial report published.");return 2;}
    }
}
