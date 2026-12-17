#include "j1979_desktop_commands.hpp"
#include "j1979_can.h"
#include "j1979_can_network.hpp"
#include "j1979_isotp.h"
#include <algorithm>
#include <charconv>
#include <filesystem>
#include <set>
#include <stdexcept>
#include <sys/stat.h>
#include <unistd.h>
namespace cd::desktop {
namespace {
using K=FieldKind;
void require(bool yes,std::string_view reason){if(!yes)throw std::invalid_argument(std::string(reason));}
Field f(std::string key,std::string label,std::string flag,K kind,std::string hint={},bool required=true,unsigned min=0,unsigned max=0){
    return {std::move(key),std::move(label),std::move(flag),std::move(hint),kind,required,min,max};
}
Field vin(){return f("vin","VIN attendu","--vin",K::vin,"17 caractères");}
Field optional_vin(){auto field=vin();field.required=false;return field;}
Field tx(){return f("tx","CAN TX (hex)","--tx",K::can_id,"7E0");}
Field rx(){return f("rx","CAN RX (hex)","--rx",K::can_id,"7E8");}
Field interface(){return f("interface","Interface SocketCAN","--interface",K::text,"can0");}
Field port(){return f("port","Port série","--port",K::text,"/dev/ttyUSB0");}
Field baud(){return f("baud","Vitesse série (bit/s)","--baud",K::decimal,"",false,1200,1000000);}
Field adapter_capture(){return f("adapter-capture","Nouvelle capture adaptateur ECR","--adapter-capture",K::output_file,"",false);}
Field profile(){return f("profile","Profil ELM CAN (6–9)","--profile",K::profile,"6");}
Field protocol(){return f("protocol","Protocole legacy (1–5)","--protocol",K::protocol,"2");}
Field source(){return f("source","Source legacy (hex, 2 chiffres)","--source",K::can_id,"10");}
Field legacy_scan_source(){auto field=source();field.required=false;return field;}
Field legacy_scan_anonymous(){
    return f("anonymous","Lecture sans en-têtes ni source sélectionnée","",K::check,"",false);
}
Field output(){return f("output","Nouveau fichier de sortie","--output",K::output_file,"");}
Field socket_evidence_output(){return f("output","Nouveau rapport JSON","--output-json",K::output_file);}
std::vector<Field> socket_monitor_fields(std::string_view selection,bool elm=false){
    std::vector<Field> fields;
    if(elm)fields={port(),f("baud","Vitesse série (bit/s)","--serial-baud",K::decimal,"38400",true,1200,1000000),profile(),tx(),rx()};
    else fields={interface(),tx(),rx(),
        f("baud","Débit CAN (auto, 250000 ou 500000 bit/s)","--baud",K::text,"auto",false)};
    fields.push_back(f("timeout","Délai global de lecture (ms)","--timeout-ms",K::decimal,"10000",true,100,30000));
    if(selection=="pid"){
        fields.push_back(f("mode","Mode SAE J1979 (1 ou 2)","--j1979-mode",K::decimal,"1",true,1,2));
        fields.push_back(f("freeze-frame","Numéro de trame (Mode 02 uniquement, décimal)","--freeze-frame",K::decimal,"",false,0,255));
    }
    if(selection=="mid")fields.push_back(f("mid","MID hexadécimal annoncé","--mid",K::text,"21"));
    if(selection=="info-type")fields.push_back(f("info-type","InfoType hexadécimal annoncé","--info-type",K::text,"02"));
    fields.push_back(socket_evidence_output());
    if(elm)fields.push_back(f("trace","Nouvelle trace adaptateur JSON","--trace-output",K::output_file));
    return fields;
}
Field report(){return f("report","Rapport source","--report",K::input_file,"");}
Field capture(bool physical){return f("capture",physical?"Nouvelle capture":"Capture source","--capture",physical?K::output_file:K::input_file,"");}
Field legacy_scan_capture(){
    auto field=capture(true);field.required=false;
    field.label="Nouvelle capture LSR (scan avec VIN)";
    return field;
}
Field legacy_scan_without_vin(){
    // Desktop admission only; the native CLI represents this by the
    // absence of --vin and --capture, not by a new transport option.
    return f("without-vin","Lecture sans VIN déclaré, rapport JSON uniquement","",K::check,"",false);
}
Field budget(unsigned initial=180000){return f("budget","Budget (ms)","--budget-ms",K::decimal,std::to_string(initial),false,1000,600000);}
Field cycles(){return f("cycles","Nombre de cycles","--cycles",K::decimal,"30",false,1,1000);}
Field interval(){return f("interval","Intervalle (ms)","--interval-ms",K::decimal,"1000",false,100,60000);}
Field pids(){return f("pids","PID hex séparés par espaces","--pid",K::pids,"0C 0D");}
Field frames(){return f("frames","Frames hex séparées par espaces","--frame",K::frames,"00");}
Field key(){return f("key","Fichier de clé local","--key-file",K::input_file,"");}
Field journal(bool physical){return f("journal",physical?"Nouveau journal SCJ":"Journal SCJ","--journal",physical?K::output_file:K::input_file,"");}
Field scan_journal(){
    auto field=journal(true);field.required=false;
    field.label="Journal SCJ (obligatoire avec VIN déclaré)";
    return field;
}
Field discover_vin(){return f("discover-vin","Découvrir le VIN (lecture seule)","--discover-vin",K::check,"",false);}
Field verify_raw_vin(){return f("discover-vin","Journal sans VIN de référence (lecture seule)","--discover-vin",K::check,"",false);}
Field directory(bool physical){return f("directory",physical?"Nouveau répertoire de journaux":"Répertoire des journaux","--journal-directory",physical?K::new_directory:K::existing_directory,"");}
Field network_directory(){
    auto field=directory(true);field.required=false;
    field.label="Répertoire de journaux (obligatoire avec VIN déclaré)";
    return field;
}
Field extended(){return f("extended","Adressage CAN 29 bits","--extended",K::check,"",false);}
Field quiet(){return f("quiet","Masquer la progression des échantillons","--quiet",K::check,"",false);}
Field raw(){return f("raw","Conserver uniquement les réponses brutes","--raw-only",K::check,"",false);}
Field window(){return f("window","Fenêtre découverte (ms)","--window-ms",K::decimal,"1500",false,1,30000);}
Field adapter_journal(){return f("adapter","Nouveau journal adaptateur EJR","--adapter-journal",K::output_file,"",false);}
Field campaign(){return f("campaign","Nouvelle capture ECP","--campaign-capture",K::output_file,"",false);}
Field projection(){return f("projection","Projection numérique","--projection",K::input_file,"");}
Field numeric_output(){return f("numeric-output","Nouveau rapport numérique","--projection-output",K::output_file,"",false);}
Field csv_output(){return f("csv-output","Nouvel export CSV","--csv",K::output_file,"",false);}
Field native_output(){return f("native-output","Nouveau rapport brut natif","--native-report-output",K::output_file,"",false);}
Field maintenance_operation(){return f("operation","Opération (clear ou evap)","--operation",K::text);}
Field maintenance_budget(){return f("budget","Budget (ms)","--budget-ms",K::decimal,"60000",true,1000,60000);}
Field maintenance_journal(){return f("journal","Nouveau journal CM/1","--journal",K::output_file);}
Field maintenance_directory(){return f("directory","Répertoire privé existant (0700)","--journal-directory",K::existing_directory);}
Field maintenance_name(){return f("journal-name","Nom simple du journal","--journal-name",K::text,"session.cm");}
Field maintenance_baseline(){return f("baseline","Nouveau rapport avant opération","--baseline",K::output_file);}
Field maintenance_intent(){return f("intent","Nouveau journal d’intention","--intent",K::output_file);}
Field engine_source(){return f("engine-source","Source moteur (hex)","--engine-source",K::can_id,"10");}
Field legacy_sources(){return f("sources","Sources documentées (hex)","--source",K::legacy_sources,"10");}
Field positional(Field field){field.flag.clear();return field;}
Field catalogue_kind(bool inventory){
    return positional(f("catalogue-kind",inventory?"Mode live ou freeze":"Source cl1, cf1, llr1, lj1, scj1, ecp1, report, historical-can ou historical-legacy","",K::text,inventory?"live":"cl1"));
}
Field catalogue_file(){return positional(f("catalogue","Catalogue JSON local","",K::input_file));}
Field reference_file(){return positional(f("reference","Référence normative locale","",K::input_file));}
Field reference_pin(){return positional(f("pin","SHA-256 indépendant de la référence","",K::text));}
std::vector<Field> catalogue_fields(bool verify){
    auto protocol_field=positional(protocol());protocol_field.required=false;protocol_field.placeholder.clear();
    auto source_field=positional(source());source_field.required=false;source_field.placeholder.clear();
    std::vector<Field> fields{catalogue_kind(false),catalogue_file(),reference_file(),reference_pin(),
        positional(capture(false)),positional(vin())};
    if(verify)fields.push_back(positional(projection()));
    fields.push_back(positional(output()));
    fields.push_back(protocol_field);fields.push_back(source_field);
    for(auto f:{positional(tx()),positional(rx()),positional(profile())}){
        f.required=false;f.placeholder.clear();fields.push_back(std::move(f));
    }
    return fields;
}
Field second_report(){return f("second-report","Deuxième rapport source","--report",K::input_file,"");}
Field optional_report(std::string key,std::string label){
    return f(std::move(key),std::move(label),"--report",K::input_file,"",false);
}
Field optional_cl1(std::string key,std::string label){
    return f(std::move(key),std::move(label),"--cl1",K::input_file,"",false);
}
Field optional_evidence(std::string key,std::string label,std::string flag){
    return f(std::move(key),std::move(label),std::move(flag),K::input_file,"",false);
}
Field optional_profile(){auto field=profile();field.required=false;field.placeholder.clear();return field;}
std::vector<Field> evidence_fields(bool verify,bool csv=false){
    std::vector<Field> fields{
        optional_evidence("scj","Journal SocketCAN SCJ","--scj"),
        optional_evidence("ecp","Capture ELM ECP","--ecp"),
        optional_cl1("cl1","Capture USB CL/1"),
        optional_report("report","Rapport brut sans journal"),
        optional_profile(),tx(),rx(),vin()};
    if(verify)fields.push_back(csv?f("csv","CSV numérique sauvegardé","--csv",K::input_file):projection());
    fields.push_back(output());return fields;
}
Field baseline(){return f("baseline","Rapport avant maintenance","--baseline",K::input_file,"",false);}
Field trace(bool write=false){return f("trace",write?"Nouvelle trace":"Trace adaptateur","--trace",write?K::output_file:K::input_file,"");}
Field offline_journal(){return f("journal","Journal source","--journal",K::input_file,"");}
Field discovery_report(){return f("discovery","Rapport de découverte","--discovery",K::input_file,"");}
Field scan_report(){return f("scan","Rapport de lecture","--scan",K::input_file,"");}
Field prefix_report(){return f("report","Rapport de préfixe","--report",K::input_file,"");}
constexpr std::string_view physical="--confirm-physical-channel";
constexpr std::string_view functional="--confirm-functional-scope";
Operation op(std::string id,std::string title,std::string description,std::string cmd,
             std::vector<Field> fields,std::string_view consent={}){
    return {std::move(id),std::move(title),std::move(description),std::move(cmd),std::string(consent),!consent.empty(),std::move(fields)};
}
unsigned parse(std::string_view v,int base,unsigned min,unsigned max,std::string_view what){
    unsigned n=0;
    const auto [end,error]=std::from_chars(v.data(),v.data()+v.size(),n,base);
    require(!v.empty()&&error==std::errc{}&&end==v.data()+v.size()&&n>=min&&n<=max,what);
    return n;
}
std::vector<std::string> words(std::string_view v){
    std::vector<std::string> out;
    for(std::size_t at=0;at<v.size();){
        while(at<v.size()&&(v[at]==' '||v[at]=='\t'||v[at]==','))++at;
        auto end=at;
        while(end<v.size()&&v[end]!=' '&&v[end]!='\t'&&v[end]!=',')++end;
        if(end>at)out.emplace_back(v.substr(at,end-at));
        at=end;
    }
    return out;
}
std::string shell_display_quote(std::string_view v){
    std::string result="'";
    for(char c:v){if(c=='\'')result+="'\\''";else result+=c;}
    result+="'";return result;
}
bool clean(std::string_view s){
    return !s.empty()&&s.size()<=4096&&s.front()!='-'&&
        std::none_of(s.begin(),s.end(),[](unsigned char c){return c<32||c==127;});
}
bool is_path(K k){return k==K::input_file||k==K::output_file||k==K::new_directory||k==K::existing_directory;}
namespace fs=std::filesystem;
// Resolve the parent, not the final component. This keeps the no-final-link
// rule while identifying aliases through symlinked directories.
fs::path normalized_destination(std::string_view value){
    std::error_code ec;
    auto path=fs::absolute(fs::path(value),ec);
    require(!ec&&!path.filename().empty(),"Chemin invalide");
    // Do not lexically collapse '..' before following directory symlinks.
    // The OS resolves symlink/.. relative to the symlink target.
    const auto parent=fs::canonical(path.parent_path(),ec);
    require(!ec&&fs::is_directory(parent,ec)&&!ec,"Répertoire parent inexistant");
    require(path.filename()!="."&&path.filename()!="..","Nom de fichier invalide");
    return parent/path.filename();
}
void reserve_path(std::set<fs::path>& paths,std::vector<fs::path>& inputs,
                  const fs::path& path,bool input){
    require(paths.insert(path).second,"Chemins de preuve et sortie distincts requis");
    if(!input)return;
    for(const auto& previous:inputs){
        std::error_code ec;
        const auto equivalent=fs::equivalent(path,previous,ec);
        require(!ec&&!equivalent,"Entrées de preuve physiquement distinctes requises");
    }
    inputs.push_back(path);
}

}
const std::vector<Operation>& operations(){
    static const std::vector<Operation> ops{
        op("can-discover","CAN — Découverte","Une requête fonctionnelle PID 00 ; ne sélectionne aucun ECU automatiquement.","--j1979-can-discover",{interface(),extended(),window(),output()},functional),
        op("can-scan","CAN — Lecture ECU","VIN, DTC, inventaires et services annoncés. Fournir un VIN et un journal SCJ, ou choisir explicitement la découverte VIN avec journal facultatif.","--j1979-can",{interface(),tx(),rx(),discover_vin(),optional_vin(),budget(),scan_journal(),output()},physical),
        op("can-physical-scan","CAN — Scan physique et projections","Un ECU, lecture seule. Export natif et projections historiques facultatives issues de la même acquisition.","scan-can",
            {interface(),tx(),rx(),discover_vin(),optional_vin(),budget(),output(),
             f("historical-output","Nouvelles projections historiques JSON","--historical-output",K::output_file,"",false)},physical),
        op("inspect-can-link","CAN — État du contrôleur et débit","Inspecte la configuration noyau sans émission CAN ; 33333 bit/s ne certifie pas le transceiver SW-CAN.","--inspect-socketcan-link",{interface()}),
        op("capture-can-passive","CAN / SW-CAN — Capture passive CSV","Écoute seule matérielle déjà configurée ; aucun envoi ni changement de mode. Direction des trames inconnue ; CSV local importable dans Android.","--capture-socketcan-passive",{interface(),f("baud","Débit CAN (bit/s)","--baud",K::decimal,"33333",true,33333,500000),f("duration","Durée maximale (ms)","--duration-ms",K::decimal,"10000",true,100,60000),output()}),
        op("gm-identity","GM / Chevrolet — Identification GMLAN","Lecture VIN et OSID sur une paire physique documentée, deux lectures indépendantes, sans programmation.","probe-gmlan-identity",{interface(),tx(),rx(),vin(),output()},physical),
        op("gm-flexfuel-vat","GM / Chevrolet — Lire les candidats FlexFuel VAT","Lecture seule 20A3 et 4D04, ECM 7E0/7E8, OS 12648907. Identité avant/après, aucune qualification de sémantique ou écriture.","probe-gmlan-identity",{interface(),vin(),output()},physical),
        op("can-live","CAN — Mesures live","Acquisition brute bornée avec relecture d’identité ; projection numérique séparée.","--j1979-live",{interface(),tx(),rx(),vin(),pids(),cycles(),interval(),budget(),journal(true),raw(),numeric_output(),csv_output(),quiet(),output()},physical),
        op("can-network","CAN — Plusieurs ECU","Découverte puis lecture ordonnée des ECU choisis, dans un budget global. VIN déclaré et journaux, ou découverte VIN brute avec journaux facultatifs.","--j1979-can-network",{interface(),extended(),f("targets","RX sélectionnés (hex)","--rx",K::can_ids,"7E8 7E9"),discover_vin(),optional_vin(),window(),budget(),network_directory(),output()},functional),
        op("can-mode08-inventory","CAN — Tests de contrôle disponibles","Inventaire Mode 08 en lecture seule, aucun actionnement.","--j1979-mode08-discover",socket_monitor_fields(""),physical),
        op("elm-mode08-inventory","ELM CAN — Tests de contrôle disponibles","Inventaire Mode 08 en lecture seule avec trace brute.","--j1979-mode08-elm-discover",socket_monitor_fields("",true),physical),
        op("verify-mode08-inventory","Hors ligne — Inventaire Mode 08","Rejoue uniquement les pages de disponibilité des tests.","--verify-j1979-mode08-inventory",{positional(report()),positional(output())}),
        op("can-pid-inventory","CAN — PID disponibles Modes 01/02","Inventaire physique des PID annoncés, avec numéro de trame explicite en Mode 02.","--j1979-pids",socket_monitor_fields("pid"),physical),
        op("elm-pid-inventory","ELM CAN — PID disponibles Modes 01/02","Inventaire des PID et conservation de la trace ELM.","--j1979-elm-pids",socket_monitor_fields("pid",true),physical),
        op("verify-pid-inventory","Hors ligne — Inventaire PID Modes 01/02","Vérifie les bitmaps et le sélecteur de trame du rapport.","--verify-j1979-pids-report",{positional(report()),positional(output())}),
        op("can-mode06-campaign","CAN — Tous les moniteurs annoncés","Lit chaque MID annoncé par un ECU dans un budget unique.","--j1979-mode06-campaign",socket_monitor_fields(""),physical),
        op("can-mode06-discover","CAN — Moniteurs disponibles","Inventaire des MID annoncés par un ECU choisi.","--j1979-mode06-discover",socket_monitor_fields(""),physical),
        op("can-mode06-read","CAN — Moniteur Mode 06","Lecture du MID annoncé sur un ECU choisi ; aucun verdict de moniteur ni validation du véhicule.","--j1979-mode06-read",socket_monitor_fields("mid"),physical),
        op("can-mode09-discover","CAN — Informations véhicule disponibles","Inventaire des InfoTypes annoncés par un ECU choisi.","--j1979-mode09-socketcan",socket_monitor_fields(""),physical),
        op("can-mode09-campaign","CAN — Informations véhicule annoncées","Lit les InfoTypes implémentés et signale ceux restant non interprétés.","--j1979-mode09-campaign",socket_monitor_fields(""),physical),
        op("can-mode09-read","CAN — Informations véhicule","Lecture d’un InfoType annoncé sur un ECU choisi ; identité du véhicule non attestée.","--j1979-mode09-read",socket_monitor_fields("info-type"),physical),
        op("elm-mode06-campaign","ELM CAN — Tous les moniteurs annoncés","Lit les MID annoncés avec conservation des échanges bruts.","--j1979-mode06-elm-campaign",socket_monitor_fields("",true),physical),
        op("elm-mode06-discover","ELM CAN — Moniteurs disponibles","Inventaire des MID annoncés sur le profil CAN choisi.","--j1979-mode06-elm-discover",socket_monitor_fields("",true),physical),
        op("elm-mode06-read","ELM CAN — Moniteur Mode 06","Lecture du MID annoncé sur le profil CAN et l’ECU choisis.","--j1979-mode06-elm-read",socket_monitor_fields("mid",true),physical),
        op("elm-mode09-discover","ELM CAN — Informations véhicule disponibles","Inventaire sur le profil CAN et l’ECU choisis.","--j1979-mode09-elm-discover",socket_monitor_fields("",true),physical),
        op("elm-mode09-campaign","ELM CAN — Informations véhicule annoncées","Lit les InfoTypes implémentés avec trace ELM.","--j1979-mode09-elm-campaign",socket_monitor_fields("",true),physical),
        op("elm-mode09-read","ELM CAN — Informations véhicule","Lecture d’un InfoType annoncé sur le profil CAN et l’ECU choisis.","--j1979-mode09-elm-read",socket_monitor_fields("info-type",true),physical),
        op("verify-elm-monitor-trace","Hors ligne — Trace ELM Mode 06/09","Rejoue les réponses AT et lie les échanges au rapport par SHA-256.","--verify-j1979-elm-monitor-trace",{positional(report()),positional(f("trace","Trace adaptateur source","--trace",K::input_file)),positional(output())}),
        op("verify-mode06-campaign","Hors ligne — Campagne Mode 06","Rejoue chaque MID annoncé et le nombre de résultats.","--verify-j1979-mode06-campaign",{positional(report()),positional(output())}),
        op("extract-mode06-campaign-mid","Hors ligne — Extraire un MID","Rejoue la campagne complète avant extraction du MID choisi.","--extract-j1979-mode06-campaign-mid",{positional(report()),positional(f("mid","MID (hex)","",K::text,"21")),positional(output())}),
        op("verify-mode06-inventory","Hors ligne — Inventaire Mode 06","Rejoue les pages MID du rapport.","--verify-j1979-mode06-inventory",{positional(report()),positional(output())}),
        op("verify-mode06-physical","Hors ligne — Rapport Mode 06","Rejoue les octets et compare les données dérivées du rapport.","--verify-j1979-mode06-report",{positional(report()),positional(output())}),
        op("verify-mode09-physical","Hors ligne — Inventaire Mode 09","Rejoue les pages de disponibilité du rapport.","--verify-j1979-mode09-report",{positional(report()),positional(output())}),
        op("verify-mode09-campaign","Hors ligne — Campagne Mode 09","Rejoue tous les InfoTypes implémentés et les types non interprétés.","--verify-j1979-mode09-campaign",{positional(report()),positional(output())}),
        op("extract-mode09-campaign-type","Hors ligne — Extraire une information véhicule","Extrait un InfoType après rejeu intégral.","--extract-j1979-mode09-campaign-type",{positional(report()),positional(f("info-type","InfoType (hex)","",K::text,"06")),positional(output())}),
        op("verify-mode09-data","Hors ligne — Données Mode 09","Rejoue l’InfoType sélectionné depuis les octets du rapport.","--verify-j1979-mode09-data-report",{positional(report()),positional(output())}),
        op("can-freeze","CAN — Trames figées","Lecture Mode 02 sur le calculateur choisi.","--j1979-freeze-can",{interface(),tx(),rx(),vin(),extended(),frames(),pids(),budget(60000),capture(true),output()},physical),
        op("elm-scan","ELM CAN — Lecture ECU","Profil ELM imposé, réponses ISO-TP, journal adaptateur facultatif.","--j1979-elm-can",{port(),baud(),profile(),tx(),rx(),vin(),budget(),adapter_capture(),adapter_journal(),campaign(),output()},physical),
        op("elm-freeze","ELM CAN — Trames figées","Lecture Mode 02 sur un profil ELM fixé et un calculateur choisi.","--j1979-elm-can-freeze",{port(),baud(),profile(),tx(),rx(),vin(),extended(),frames(),pids(),budget(60000),capture(true),adapter_capture(),adapter_journal(),output()},physical),
        op("elm-live","ELM CAN — Mesures live","Acquisition CAN via adaptateur série, sélection physique.","--j1979-elm-live",{port(),baud(),profile(),tx(),rx(),vin(),pids(),cycles(),interval(),budget(),adapter_capture(),adapter_journal(),campaign(),native_output(),raw(),numeric_output(),csv_output(),quiet(),output()},physical),
        op("legacy-discover","Legacy — Découverte","J1850, ISO 9141 ou KWP : un protocole sélectionné.","--j1979-legacy-discover",{port(),protocol(),f("baud","Vitesse série","--baud",K::decimal,"38400",false,1200,1000000),output()},physical),
        op("legacy-scan","Legacy — Lecture source","Choisir une source ou la lecture sans en-têtes. Sans VIN déclaré, le rapport ne confirme pas l’identité et aucune capture LSR n’est créée.","--j1979-legacy",{port(),baud(),protocol(),legacy_scan_anonymous(),legacy_scan_source(),legacy_scan_without_vin(),optional_vin(),budget(),legacy_scan_capture(),output()},physical),
        op("legacy-live","Legacy — Mesures live","Mesures de la source sélectionnée, avec trace LLR.","--j1979-legacy-live",{port(),baud(),protocol(),source(),vin(),pids(),cycles(),interval(),budget(),raw(),capture(true),csv_output(),quiet(),output()},physical),
        op("legacy-freeze","Legacy — Trames figées","Mode 02, source de réponse sélectionnée.","--j1979-legacy-freeze",{port(),baud(),protocol(),source(),vin(),frames(),pids(),budget(),capture(true),output()},physical),
        op("usb-scan","USB natif — Lecture ECU","Capture CJ/1 via connecteur natif et clé locale.","--j1979-usb",{port(),key(),tx(),rx(),vin(),extended(),budget(60000),capture(true),output()},physical),
        op("usb-freeze","USB natif — Trames figées","Capture CF/1 via connecteur natif.","--j1979-freeze-native",{port(),key(),tx(),rx(),vin(),frames(),pids(),budget(),capture(true),output()},physical),
        op("usb-live","USB natif — Mesures live","Capture CL/1 via connecteur natif.","--j1979-live-usb-native",{port(),key(),tx(),rx(),vin(),extended(),pids(),cycles(),interval(),budget(),capture(true),numeric_output(),csv_output(),output()},physical),
        op("usb-archive","USB natif — Récupérer un journal existant","Lit une archive CM/1 conservée par le connecteur, sans rejouer la maintenance.","--j1979-maintenance-archive",{port(),key(),maintenance_operation(),tx(),rx(),extended(),vin(),maintenance_budget(),maintenance_journal(),output()},physical),
        op("can-maintenance","Maintenance — CAN direct","Mode 04 ou 08 sur ECM primaire uniquement. Répertoire privé et intention durable ; aucun réessai automatique.","--j1979-maintenance-can",{interface(),maintenance_operation(),tx(),rx(),extended(),vin(),maintenance_budget(),maintenance_directory(),maintenance_name(),output()},physical),
        op("elm-maintenance","Maintenance — ELM CAN","Mode 04 ou 08 sur ECM primaire, profil CAN explicite. Conserver les preuves adaptateur.","--j1979-elm-can-maintenance",{port(),baud(),profile(),maintenance_operation(),tx(),rx(),extended(),vin(),maintenance_budget(),maintenance_directory(),maintenance_name(),adapter_capture(),adapter_journal(),output()},physical),
        op("usb-maintenance","Maintenance — USB natif","Mode 04 ou 08 avec authentification locale, journal durable et contrôle du contexte.","--j1979-maintenance-usb",{port(),key(),maintenance_operation(),tx(),rx(),extended(),vin(),maintenance_budget(),maintenance_journal(),output()},physical),
        op("legacy-maintenance","Maintenance — Legacy (portée fonctionnelle)","Attention : des calculateurs hors de la liste observée peuvent être affectés. Baseline et intention séparés.","--j1979-legacy-maintenance",{port(),baud(),protocol(),maintenance_operation(),engine_source(),legacy_sources(),vin(),maintenance_budget(),maintenance_baseline(),maintenance_intent(),output()},functional),
        op("inspect-scj","Hors ligne — Inspection SCJ","Rejoue les callbacks sans connexion au véhicule.","inspect-socketcan-journal",{journal(false),tx(),rx(),verify_raw_vin(),optional_vin(),output()}),
        op("recover-scj","Hors ligne — Récupération SCJ","Reconstruit un rapport seulement si le journal contient un terminal vérifié.","recover-socketcan-report",{journal(false),tx(),rx(),verify_raw_vin(),optional_vin(),output()}),
        op("verify-scj","Hors ligne — Vérification SCJ","Compare le journal à son rapport exact.","verify-socketcan-journal",{journal(false),report(),tx(),rx(),verify_raw_vin(),optional_vin(),output()}),
        op("verify-network","Hors ligne — Vérification réseau","Rattache chaque journal SCJ au rapport réseau et à la découverte.","verify-network-journals",{report(),directory(false),interface(),verify_raw_vin(),optional_vin(),output()}),
        op("project-live","Hors ligne — Projection live","Reconstitue les valeurs et statistiques après vérification d’identité.","project-native-live",{report(),tx(),rx(),vin(),output()}),
        op("project-live-evidence","Hors ligne — Projection depuis la preuve originale","Rejoue SCJ, ECP ou CL/1 et lie le rapport à la source.","project-live-evidence",evidence_fields(false)),
        op("csv-raw-live","Hors ligne — Export brut CAN/ELM","Rejoue un journal SCJ ou ECP en mode brut, sans interprétation.","export-raw-live-csv",{optional_evidence("scj","Journal SocketCAN SCJ","--scj"),optional_evidence("ecp","Capture ELM ECP","--ecp"),optional_profile(),tx(),rx(),vin(),output()}),
        op("verify-raw-live","Hors ligne — Vérifier CSV brut CAN/ELM","Compare les octets du CSV avec un nouveau rejeu du journal original.","verify-raw-live-csv",{optional_evidence("scj","Journal SocketCAN SCJ","--scj"),optional_evidence("ecp","Capture ELM ECP","--ecp"),optional_profile(),tx(),rx(),vin(),f("csv","CSV brut sauvegardé","--csv",K::input_file),output()}),
        op("verify-live-evidence-csv","Hors ligne — Vérifier CSV numérique","Rejoue la preuve originale et vérifie les octets du CSV numérique, sans attester le matériel.","verify-live-evidence-csv",evidence_fields(true,true)),
        op("csv-live-evidence","Hors ligne — CSV depuis la preuve originale","Rejoue la campagne avant les mesures numériques.","export-live-evidence-csv",evidence_fields(false)),
        op("verify-live-evidence","Hors ligne — Vérification de preuve numérique","Contrôle le rapport numérique depuis le journal ou la capture.","verify-live-evidence",evidence_fields(true)),
        op("csv-live","Hors ligne — CSV CAN","Export des échantillons et signaux ; données manquantes non remplacées par zéro.","export-native-live-csv",{report(),tx(),rx(),vin(),output()}),
        op("verify-projection","Hors ligne — Vérification projection","Vérifie une projection numérique contre le rapport brut.","verify-native-live-projection",{report(),projection(),tx(),rx(),vin(),output()}),
        op("csv-legacy-raw","Hors ligne — CSV brut legacy","Export brut historique CRLF, sans valeurs calculées.","export-legacy-live-raw-csv",{capture(false),protocol(),source(),vin(),output()}),
        op("verify-csv-legacy-raw","Hors ligne — Vérifier CSV brut legacy","Compare les octets du CSV au rejeu LLR original.","verify-legacy-live-raw-csv",{capture(false),protocol(),source(),vin(),f("csv","CSV brut source","--csv",K::input_file),output()}),
        op("csv-legacy","Hors ligne — CSV legacy","Projection depuis la capture LLR, pas depuis des valeurs déjà éditées.","export-legacy-live-csv",{capture(false),protocol(),source(),vin(),output()}),
        op("verify-csv-legacy","Hors ligne — Vérifier CSV legacy","Rejoue la capture LLR et compare le CSV long à l’original.","verify-legacy-live-csv",{capture(false),protocol(),source(),vin(),f("csv","CSV source","--csv",K::input_file),output()}),
        op("export-cj1-history","Hors ligne — Export CJ/1 compatible historique","Reconstruit le rapport historique et conserve les déclarations de l’opérateur séparées des observations.","export-j1979-capture",{f("capture","Capture CJ/1","--input",K::input_file),f("vehicle","Véhicule déclaré","--vehicle",K::text),f("ecu","ECU déclaré","--ecu",K::text),f("connector","Connecteur déclaré","--connector",K::text),optional_vin(),output()}),
        op("verify-cj1","Hors ligne — Vérification CJ/1","Vérifie le rapport embarqué historique contre la capture.","verify-j1979-capture",{capture(false),report(),optional_vin(),output()}),
        op("verify-cf1","Hors ligne — Vérification CF/1","Vérifie le rapport historique de trames figées contre la capture.","verify-native-freeze",{capture(false),report(),vin(),output()}),
        op("verify-legacy","Hors ligne — Scan legacy historique","Rejeu de la source sélectionnée et des champs dérivés.","verify-legacy",{report(),vin(),output()}),
        op("verify-live","Hors ligne — Live historique","Rejeu d’un rapport historique et de ses statistiques.","verify-live",{report(),vin(),output()}),
        op("verify-freeze","Hors ligne — Freeze historique CAN","Reconstruction de la recette et des déclencheurs.","verify-freeze",{report(),vin(),output()}),
        op("verify-legacy-freeze","Hors ligne — Freeze historique legacy","Reconstruction des échanges de la source sélectionnée.","verify-legacy-freeze",{report(),vin(),output()}),
        op("verify-legacy-live-comparison","Hors ligne — Vérifier comparaison legacy","Rejoue les enregistrements originaux et compare le rapport conservé.","verify-legacy-live-comparison",{f("first-recording","Premier enregistrement","--recording",K::input_file),f("second-recording","Deuxième enregistrement","--recording",K::input_file),protocol(),source(),vin(),f("comparison","Comparaison source","--comparison",K::input_file),output()}),
        op("compare-legacy-live","Hors ligne — Comparer les mesures legacy","Compare deux enregistrements numériques originaux LLR/LJ de la même source.","compare-legacy-live",{f("first-recording","Premier enregistrement","--recording",K::input_file),f("second-recording","Deuxième enregistrement","--recording",K::input_file),protocol(),source(),vin(),output()}),
        op("compare-native-live","Hors ligne — Comparer les mesures CAN et USB","Compare les preuves originales SCJ, ECP, CL/1 et les rapports bruts.","compare-native-live",{optional_report("report","Premier rapport CAN/ELM"),optional_report("second-report","Deuxième rapport CAN/ELM"),optional_cl1("cl1","Première capture CL/1"),optional_cl1("second-cl1","Deuxième capture CL/1"),optional_evidence("scj","Premier journal SCJ","--scj"),optional_evidence("second-scj","Deuxième journal SCJ","--scj"),optional_evidence("ecp","Première capture ECP","--ecp"),optional_evidence("second-ecp","Deuxième capture ECP","--ecp"),optional_profile(),tx(),rx(),vin(),output()}),
        op("compare-live","Hors ligne — Comparer les mesures historiques","Compare les rapports historiques sans interroger le véhicule.","compare-live",{report(),second_report(),vin(),output()}),
        op("verify-network-report","Hors ligne — Rapport réseau","Vérifie le rapport réseau sans journaux SCJ, y compris une découverte VIN brute. Indiquer le VIN indépendant pour un rapport déclaré.","verify-network",{report(),optional_vin(),output()}),
        op("verify-can-mutation","Hors ligne — Maintenance CAN historique","Vérifie la cohérence des preuves existantes ; aucune émission.","verify-can-mutation",{report(),baseline(),vin(),output()}),
        op("verify-legacy-mutation","Hors ligne — Maintenance legacy historique et native","Vérifie les preuves existantes ; aucune émission. Pour un rapport natif avec tentative, joindre baseline et intention.","verify-legacy-mutation",{report(),baseline(),f("intent","Rapport d’intention natif","--intent",K::input_file,"",false),vin(),output()}),
        op("verify-legacy-discovery","Hors ligne — Découverte legacy","Vérifie les données de découverte sauvegardées.","verify-legacy-discovery",{report(),output()}),
        op("compare-legacy-discovery","Hors ligne — Rapprocher découverte et scan","Compare la découverte et le rapport de lecture.","compare-legacy-discovery-scan",{discovery_report(),scan_report(),output()}),
        op("inspect-can-plan","Hors ligne — Plan CAN natif","Reconstitue la séquence de lecture CAN à partir du rapport brut ; paire et VIN indépendants.","--inspect-j1979-native-can-plan",{positional(tx()),positional(rx()),positional(vin()),positional(report()),positional(output())}),
        op("compare-dpf-reports","Hors ligne — Comparer deux états FAP","Compare deux rapports CAN Linux/Windows ou Android physique sélectionné, même VIN et ECU ; débit et provenance non attestés.","--compare-j1979-dpf-reports",{positional(tx()),positional(rx()),positional(vin()),positional(report()),positional(second_report()),positional(output())}),
        op("inspect-dpf-report","Hors ligne — État FAP","Rejoue le rapport natif d’un ECU et présente TID 02, carburant, état FAP, vitesse et régime ; aucune activation.","--inspect-j1979-dpf-report",{positional(tx()),positional(rx()),positional(vin()),positional(report()),positional(output())}),
        op("inspect-can-vin-discovery","Hors ligne — Découverte VIN CAN","Rejoue un rapport SocketCAN sans VIN déclaré ; ne valide pas l’identité physique du véhicule.","--inspect-j1979-native-can-discovery",{positional(tx()),positional(rx()),positional(report()),positional(output())}),
        op("inspect-can-live-report","Hors ligne — Plan live CAN natif","Reconstitue les cycles et les échanges bruts ; ne certifie pas une acquisition physique.","--inspect-j1979-native-live",{positional(tx()),positional(rx()),positional(vin()),positional(report()),positional(output())}),
        op("inspect-historical-network","Hors ligne — Réseau CAN historique","Vérifie la campagne historique avec le VIN attendu.","--inspect-j1979-historical-can-network",{positional(vin()),positional(report()),positional(output())}),
        op("inspect-historical-can-plan","Hors ligne — Plan CAN historique","Vérifie un rapport sans connexion au véhicule. Pour un ancien export Python autonome, choisir socketcan ; laisser le VIN vide seulement si le rapport n’en déclare pas.","--inspect-j1979-historical-can-plan",{positional(f("order","Format (historical, android ou socketcan)","",K::text,"historical")),positional(optional_vin()),positional(report()),positional(output())}),
        op("inspect-can-discovery-report","Hors ligne — Découverte CAN historique","Reconstruit les réponses de découverte ; ne sélectionne aucun ECU.","--inspect-j1979-can-discovery-report",{positional(report()),positional(output())}),
        op("inspect-historical-legacy-discovery","Hors ligne — Découverte legacy historique","Inspecte le rapport sauvegardé, sans ouvrir le port série.","--inspect-j1979-historical-legacy-discovery",{positional(report()),positional(output())}),
        op("bind-historical-legacy-discovery","Hors ligne — Lier découverte legacy et capture","Rapproche la découverte et le scan LSR/1 pour le VIN, le protocole et la source choisis.","--bind-j1979-historical-legacy-discovery",{positional(protocol()),positional(source()),positional(vin()),positional(discovery_report()),positional(capture(false)),positional(output())}),
        op("verify-native-freeze-capture","Hors ligne — Vérifier CF/1 natif","Compare le rapport natif de trames figées à la capture complète.","--verify-j1979-freeze-native",{positional(capture(false)),positional(report()),positional(output()),positional(vin())}),
        op("inspect-can-maintenance-history","Hors ligne — Maintenance CAN avec preuves historiques","Reconstitue les observations historiques. Baseline séparé facultatif si déjà incorporé au rapport.","--inspect-j1979-historical-can-maintenance",{positional(vin()),positional(report()),positional(baseline()),positional(output())}),
        op("inspect-legacy-maintenance-evidence","Hors ligne — Maintenance legacy et intention","Rapproche les trois journaux. Un fichier absent ne prouve pas une opération réussie.","--inspect-j1979-legacy-maintenance",{positional(vin()),positional(report()),positional(baseline()),positional(f("intent","Rapport d’intention","",K::input_file,"",false)),positional(output())}),
        op("replay-legacy-discovery-raw","Hors ligne — Rejouer les octets de découverte legacy","Reconstitue la découverte depuis les fichiers de réponse et ATDPN indépendants.","--inspect-j1979-legacy-discovery",{positional(protocol()),positional(f("raw-response","Réponse brute","",K::input_file)),positional(f("raw-probe","Réponse ATDPN brute","",K::input_file)),positional(output())}),
        op("verify-cl1-raw","Hors ligne — Vérifier CSV brut CL/1","Rejoue la capture USB et compare exactement les octets du CSV sauvegardé.","--verify-j1979-live-native-raw-csv",{positional(capture(false)),positional(vin()),positional(f("csv","CSV brut source","",K::input_file)),positional(output())}),
        op("csv-cl1-raw","Hors ligne — CSV brut CL/1 historique","Export des observations acceptées sans interprétation numérique ; conserve les résultats négatifs et les délais expirés.","--export-j1979-live-native-raw-csv",{positional(capture(false)),positional(vin()),positional(output())}),
        op("project-cl1-compat","Hors ligne — Projection CL/1 historique","Compatibilité du format historique ; la paire CAN est déclarée par la capture et le VIN est fourni indépendamment.","--project-j1979-live-native",{positional(capture(false)),positional(vin()),positional(output())}),
        op("csv-cl1-compat","Hors ligne — CSV CL/1 historique","Export scalaire compatible ; aucune attestation matérielle.","--export-j1979-live-native-values-csv",{positional(capture(false)),positional(vin()),positional(output())}),
        op("verify-cl1-compat","Hors ligne — Vérifier projection CL/1 historique","Rejoue la capture et compare le rapport scalaire ; la paire CAN provient de la capture.","--verify-j1979-live-native-projection",{positional(capture(false)),positional(vin()),positional(projection()),positional(output())}),
        op("verify-cl1-csv-compat","Hors ligne — Vérifier CSV scalaire historique","Rejoue la capture et compare le CSV scalaire ; la paire CAN provient de la capture.","--verify-j1979-live-native-values-csv",{positional(capture(false)),positional(vin()),positional(f("csv","CSV scalaire source","",K::input_file)),positional(output())}),
        op("inspect-native-live","Hors ligne — Lire CL/1","Reconstruit un rapport de campagne USB live depuis sa capture.","--inspect-j1979-live-native",{positional(capture(false)),positional(vin()),positional(output())}),
        op("project-cl1","Hors ligne — Projection numérique CL/1","Interprète les mesures USB depuis la capture originale.","project-cl1-live",{capture(false),tx(),rx(),vin(),output()}),
        op("csv-cl1","Hors ligne — CSV CL/1","Exporte les mesures USB et les données absentes.","export-cl1-live-csv",{capture(false),tx(),rx(),vin(),output()}),
        op("verify-cl1-projection","Hors ligne — Vérifier projection CL/1","Reconstitue la projection depuis la capture originale.","verify-cl1-live-projection",{capture(false),projection(),tx(),rx(),vin(),output()}),
        op("application-evidence","Hors ligne — Réponse J1979","Décode une réponse corrélée à la requête selon le catalogue historique ; aucune attestation du véhicule ni des échelles live.",
            "--inspect-j1979-application",{positional(f("request","Requête (hex)","",K::text,"010C")),
                positional(f("response","Réponse (hex)","",K::text,"410C1AF8")),positional(output())}),
        op("mode06-tests","Hors ligne — Tests Mode 06","Décode les valeurs brutes et les échelles définies, sans attribuer de verdict ni véhicule.",
            "--inspect-j1979-mode06-tests",{positional(f("request","Requête Mode 06 (4 hex)","",K::text,"0621")),
                positional(f("response","Réponse 46xx (9 octets par test)","",K::text)),
                positional(output())}),
        op("mode06-availability","Hors ligne — MID Mode 06 disponibles","Décode une réponse 46xx, sans attester le calculateur ni conclure sur les moniteurs.",
            "--inspect-j1979-mode06-availability",{positional(f("request","Requête Mode 06 (4 hex)","",K::text,"0600")),
                positional(f("response","Réponse Mode 06 (12 hex)","",K::text,"460080000001")),positional(output())}),
        op("inspect-portable-cl1","Hors ligne — Rapport CL/1 portable","Reconstruit le rapport intégral depuis un terminal CL/1 valide.","--inspect-j1979-live-portable",{positional(capture(false)),positional(vin()),positional(output())}),
        op("verify-portable-cl1","Hors ligne — Vérifier rapport CL/1 portable","Vérifie les observations et compteurs du rapport, sans certifier les déclarations du connecteur.","--verify-j1979-live-portable",{positional(capture(false)),positional(vin()),positional(report()),positional(output())}),
        op("inspect-portable-cl1-prefix","Hors ligne — Préfixe CL/1 portable","Inspecte une capture interrompue au format Android/Windows, sans conclure à un succès.","--inspect-j1979-live-portable-prefix",{positional(capture(false)),positional(vin()),positional(output())}),
        op("verify-portable-cl1-prefix","Hors ligne — Vérifier préfixe CL/1 portable","Rejoue le préfixe original et compare chaque observation.","--verify-j1979-live-portable-prefix",{positional(capture(false)),positional(vin()),positional(report()),positional(output())}),
        op("compare-cl1-scalar","Hors ligne — Comparer CL/1","Compare les acquisitions originales selon le même contrat Android/Windows.","--compare-j1979-cl1-scalar",{f("first-recording","Première capture","--capture",K::input_file),f("second-recording","Deuxième capture","--capture",K::input_file),tx(),rx(),extended(),vin(),output()}),
        op("verify-cl1-comparison","Hors ligne — Vérifier comparaison CL/1","Rejoue les fichiers originaux et vérifie le rapport.","--verify-j1979-cl1-scalar-comparison",{f("first-recording","Première capture","--capture",K::input_file),f("second-recording","Deuxième capture","--capture",K::input_file),tx(),rx(),extended(),vin(),f("comparison","Comparaison source","--comparison",K::input_file),output()}),
        op("project-cl1-scalar","Hors ligne — Projection scalaire portable","Format commun Android et Windows.","project-cl1-scalar",{capture(false),tx(),rx(),vin(),output()}),
        op("csv-cl1-scalar","Hors ligne — CSV scalaire portable","Export scalaire depuis la capture USB originale.","export-cl1-scalar-csv",{capture(false),tx(),rx(),vin(),output()}),
        op("verify-cl1-scalar","Hors ligne — Vérification scalaire portable","Vérifie un export Android, Windows ou Linux.","verify-cl1-scalar",{capture(false),projection(),tx(),rx(),vin(),output()}),
        op("verify-cl1-scalar-csv","Hors ligne — Vérification CSV scalaire portable","Vérifie un export Android, Windows ou Linux.","verify-cl1-scalar-csv",{capture(false),f("csv","CSV scalaire source","--csv",K::input_file),tx(),rx(),vin(),output()}),
        op("inspect-native-live-prefix","Hors ligne — Préfixe CL/1","Inspecte une capture live partielle sans prétendre à sa complétude.","--inspect-j1979-live-native-prefix",{positional(capture(false)),positional(vin()),positional(output())}),
        op("verify-native-live","Hors ligne — Vérifier CL/1","Compare le rapport live à la capture USB native.","--verify-j1979-live-native",{positional(capture(false)),positional(report()),positional(output()),positional(vin())}),
        op("verify-native-live-prefix","Hors ligne — Vérifier préfixe CL/1","Compare uniquement les observations du préfixe.","--verify-j1979-live-native-prefix",{positional(capture(false)),positional(prefix_report()),positional(output()),positional(vin())}),
        op("inspect-catalogue","Hors ligne — Inventaire du catalogue","Contrôle la référence locale et les définitions, sans prétendre à une certification SAE.","--inspect-j1979-catalogue",{catalogue_kind(true),catalogue_file(),reference_file(),reference_pin(),positional(output())}),
        op("project-catalogue","Hors ligne — Projection du catalogue","Rejoue les observations originales et applique les définitions documentées. Un rapport seul ne prouve pas le transport.","--project-j1979-catalogue",catalogue_fields(false)),
        op("verify-catalogue","Hors ligne — Vérifier la projection catalogue","Reconstruit les mesures exactes depuis la capture et la référence locale.","--verify-j1979-catalogue",catalogue_fields(true)),
        op("csv-catalogue","Hors ligne — CSV exact du catalogue","Valeurs rationnelles exactes, provenance et états non interprétés.","--export-j1979-catalogue-csv",catalogue_fields(false)),
        op("verify-catalogue-csv","Hors ligne — Vérifier CSV du catalogue","Compare les octets du CSV avec le rejeu original.","--verify-j1979-catalogue-csv",catalogue_fields(true)),
        op("inspect-native-freeze","Hors ligne — Lire CF/1","Reconstruit les résultats de trames figées depuis la capture.","--inspect-j1979-freeze-native",{positional(capture(false)),positional(vin()),positional(output())}),
        op("inspect-native-freeze-prefix","Hors ligne — Préfixe CF/1","Inspecte la partie conservée d’une capture interrompue.","--inspect-j1979-freeze-native-prefix",{positional(capture(false)),positional(vin()),positional(output())}),
        op("verify-native-freeze-prefix","Hors ligne — Vérifier préfixe CF/1","Compare un rapport partiel à son préfixe de capture.","--verify-j1979-freeze-native-prefix",{positional(capture(false)),positional(prefix_report()),positional(output()),positional(vin())}),
        op("inspect-native-campaign","Hors ligne — Lire CJ/1","Reconstruit la campagne de lecture depuis la capture USB.","--inspect-j1979-campaign",{positional(capture(false)),positional(vin()),positional(output())}),
        op("verify-native-campaign","Hors ligne — Vérifier CJ/1 natif","Vérifie le rapport natif contre la capture.","--verify-j1979-campaign",{positional(capture(false)),positional(report()),positional(output()),positional(vin())}),
        op("inspect-native-maintenance","Hors ligne — Lire CM/1","Inspecte le journal de maintenance, sans réexécuter l’opération.","--inspect-j1979-maintenance",{positional(offline_journal()),positional(vin()),positional(output())}),
        op("inspect-native-maintenance-prefix","Hors ligne — Préfixe CM/1","Inspecte un journal interrompu sans conclure à la réussite.","--inspect-j1979-maintenance-prefix",{positional(offline_journal()),positional(vin()),positional(output())}),
        op("verify-native-maintenance","Hors ligne — Vérifier CM/1","Compare un rapport de maintenance au journal existant.","--verify-j1979-maintenance",{positional(offline_journal()),positional(report()),positional(output()),positional(vin())}),
        op("verify-native-archive","Hors ligne — Vérifier archive CU/5","Compare le rapport et le journal CM/1 récupéré, sans ouvrir de connecteur.","--verify-j1979-maintenance-archive",{positional(offline_journal()),positional(report()),positional(output()),positional(vin())}),
        op("verify-native-maintenance-prefix","Hors ligne — Vérifier préfixe CM/1","Vérifie le rapport de préfixe sans rejouer de mutation.","--verify-j1979-maintenance-prefix",{positional(offline_journal()),positional(prefix_report()),positional(output()),positional(vin())}),
        op("inspect-elm-campaign","Hors ligne — Lire ECP","Rejoue une campagne ELM conservée sur disque.","--inspect-j1979-elm-campaign",{positional(profile()),positional(tx()),positional(rx()),positional(vin()),positional(capture(false)),positional(output())}),
        op("verify-elm-campaign","Hors ligne — Vérifier ECP","Compare le rapport à la campagne ELM conservée.","--verify-j1979-elm-campaign",{positional(profile()),positional(tx()),positional(rx()),positional(vin()),positional(capture(false)),positional(report()),positional(output())}),
        op("inspect-elm-journal","Hors ligne — Lire EJR","Inspecte le journal adaptateur ELM.","--inspect-j1979-elm-journal",{positional(profile()),positional(tx()),positional(rx()),positional(vin()),positional(offline_journal()),positional(output())}),
        op("recover-elm-journal","Hors ligne — Récupérer ECR","Reconstruit une trace depuis le journal EJR terminal.","--recover-j1979-elm-journal",{positional(profile()),positional(tx()),positional(rx()),positional(vin()),positional(offline_journal()),positional(output())}),
        op("verify-elm-recovered-trace","Hors ligne — Vérifier la trace ECR récupérée","Compare un journal EJR scellé à une trace ECR conservée séparément.","--verify-j1979-elm-recovered-trace",{positional(profile()),positional(tx()),positional(rx()),positional(vin()),positional(offline_journal()),positional(trace()),positional(output())}),
        op("inspect-elm-trace","Hors ligne — Lire ECR","Inspecte les échanges adaptateur sauvegardés.","--inspect-j1979-elm-trace",{positional(profile()),positional(tx()),positional(rx()),positional(vin()),positional(trace()),positional(output())}),
        op("verify-elm-trace","Hors ligne — Vérifier ECR","Compare une trace adaptateur à une capture existante.","--verify-j1979-elm-trace",{positional(profile()),positional(tx()),positional(rx()),positional(vin()),positional(trace()),positional(capture(false)),positional(output())}),
        op("verify-elm-journal","Hors ligne — Vérifier EJR","Compare un journal adaptateur scellé à une capture existante.","--verify-j1979-elm-journal",{positional(profile()),positional(tx()),positional(rx()),positional(vin()),positional(offline_journal()),positional(capture(false)),positional(output())}),
        op("inspect-legacy-live","Hors ligne — Lire LLR","Rejoue les mesures legacy depuis la capture.","--inspect-j1979-legacy-live",{positional(protocol()),positional(source()),positional(vin()),positional(capture(false)),positional(output())}),
        op("verify-legacy-live-capture","Hors ligne — Vérifier LLR","Compare un rapport legacy à sa capture live.","--verify-j1979-legacy-live",{positional(protocol()),positional(source()),positional(vin()),positional(capture(false)),positional(report()),positional(output())}),
        op("inspect-legacy-freeze","Hors ligne — Lire LFR","Reconstruit les trames figées legacy depuis la capture.","--inspect-j1979-legacy-freeze",{positional(protocol()),positional(source()),positional(vin()),positional(capture(false)),positional(output())}),
        op("verify-legacy-freeze-capture","Hors ligne — Vérifier LFR","Compare le rapport legacy à sa capture de trames figées.","--verify-j1979-legacy-freeze",{positional(protocol()),positional(source()),positional(vin()),positional(capture(false)),positional(report()),positional(output())}),
        op("inspect-legacy-scan","Hors ligne — Lire LSR","Reconstruit le scan legacy depuis la capture.","--inspect-j1979-legacy-scan",{positional(protocol()),positional(source()),positional(vin()),positional(capture(false)),positional(output())}),
        op("verify-legacy-scan-capture","Hors ligne — Vérifier LSR","Compare le rapport legacy à sa capture de lecture.","--verify-j1979-legacy-scan",{positional(protocol()),positional(source()),positional(vin()),positional(capture(false)),positional(report()),positional(output())}),
        op("verify-legacy-journal-report","Hors ligne — Vérifier journal, capture et rapport legacy","Compare les trois fichiers indépendants sans communication véhicule.","--verify-j1979-legacy-journal-report",{positional(protocol()),positional(source()),positional(vin()),positional(offline_journal()),positional(capture(false)),positional(report()),positional(output())}),
        op("verify-legacy-journal-capture","Hors ligne — Vérifier capture legacy","Compare la capture LSR/LFR/LLR conservée au journal original scellé.","--verify-j1979-legacy-journal-capture",{positional(protocol()),positional(source()),positional(vin()),positional(offline_journal()),positional(capture(false)),positional(output())}),
        op("inspect-legacy-journal","Hors ligne — Lire LJ","Inspecte le journal d’une campagne legacy.","--inspect-j1979-legacy-journal",{positional(protocol()),positional(source()),positional(vin()),positional(offline_journal()),positional(output())}),
        op("project-legacy-live-journal","Hors ligne — Projection live depuis LJ","Rejeu du journal original avec VIN et source indépendants.","--project-j1979-legacy-live-journal",{positional(protocol()),positional(source()),positional(vin()),positional(offline_journal()),positional(output())}),
        op("csv-legacy-live-journal","Hors ligne — CSV live depuis LJ","Reconstitue LLR avant export des mesures.","--export-j1979-legacy-live-journal-csv",{positional(protocol()),positional(source()),positional(vin()),positional(offline_journal()),positional(output())}),
        op("verify-csv-legacy-live-journal","Hors ligne — Vérifier CSV live depuis LJ","Compare le CSV long au rejeu du journal scellé.","--verify-j1979-legacy-live-journal-csv",{positional(protocol()),positional(source()),positional(vin()),positional(offline_journal()),positional(f("csv","CSV source","",K::input_file)),positional(output())}),
        op("csv-legacy-raw-journal","Hors ligne — CSV brut depuis LJ","Reconstruit le CSV brut depuis le journal original scellé.","--export-j1979-legacy-live-journal-raw-csv",{positional(protocol()),positional(source()),positional(vin()),positional(offline_journal()),positional(output())}),
        op("verify-csv-legacy-raw-journal","Hors ligne — Vérifier CSV brut LJ","Compare le CSV au rejeu du journal scellé et lie les trois empreintes.","--verify-j1979-legacy-live-journal-raw-csv",{positional(protocol()),positional(source()),positional(vin()),positional(offline_journal()),positional(f("csv","CSV brut source","",K::input_file)),positional(output())}),
        op("verify-legacy-live-journal","Hors ligne — Vérifier projection LJ","Vérifie la projection numérique et les empreintes.","--verify-j1979-legacy-live-journal",{positional(protocol()),positional(source()),positional(vin()),positional(offline_journal()),positional(report()),positional(output())}),
        op("recover-legacy-journal","Hors ligne — Récupérer LJ","Reconstruit la capture canonique d’une campagne terminée.","--recover-j1979-legacy-journal",{positional(protocol()),positional(source()),positional(vin()),positional(offline_journal()),positional(output())}),
        op("knowledge-compare","Knowledge / FlexFuel — Comparer deux images","Comparaison binaire locale, sans écriture ni envoi. Aucun décodage de table n’est supposé.","--knowledge-compare",
            {positional(f("reference","Image de référence","",K::input_file)),positional(f("candidate","Image à comparer","",K::input_file))}),
        op("knowledge-key-status","Knowledge — Vérifier la clé intégrée","Vérifie la présence de l’enveloppe native sans révéler la clé ni contacter Firebase.","--knowledge-key-status",{}),
        op("knowledge-head","Knowledge — Vérifier la version GitHub","Lit et vérifie le manifeste signé, sans installer le corpus ni transmettre d’identifiant.","--knowledge-head",{}),
        op("knowledge-inspect","Knowledge — Vérifier le corpus GitHub","Télécharge, vérifie et déchiffre le corpus en mémoire ; affiche les nombres de fiches et sources.","--knowledge-inspect",{}),
        op("knowledge-sync","Knowledge — Actualiser le cache","Installe le corpus signé chiffré sans écraser une version plus récente.","--knowledge-sync",{}),
        op("knowledge-status","Knowledge — État du cache local","Vérifie le cache hors connexion.","--knowledge-status",{}),
        op("knowledge-query","Knowledge — Rechercher une référence","Recherche documentaire hors ligne, sans confirmer l’applicabilité au véhicule.","--knowledge-query",{positional(f("dtc","DTC / FLEXFUEL / PID:01:52","",K::text))}),
        op("knowledge-query-vehicle","Knowledge — Rechercher pour un véhicule","Classe les références par marque, modèle, année et moteur déclarés.","--knowledge-query",
            {positional(f("dtc","DTC / FLEXFUEL / PID:01:52","",K::text)),f("make","Marque","--vehicle",K::text),positional(f("model","Modèle","",K::text)),positional(f("model-year","Année modèle","",K::decimal,"",true,1886,2100)),positional(f("engine","Code moteur (facultatif)","",K::text,"",false))})
    };
    return ops;
}
Consent consent_for(const Operation& op){
    if(!op.physical)return Consent::none;
    if(op.command=="--j1979-maintenance-archive")return Consent::archive;
    if(op.command=="--j1979-legacy-maintenance")return Consent::vehicle_wide;
    if(op.command=="--j1979-maintenance-can"||op.command=="--j1979-elm-can-maintenance"||
       op.command=="--j1979-maintenance-usb")return Consent::maintenance;
    return Consent::read;
}
bool mutating(Consent c) noexcept{return c==Consent::maintenance||c==Consent::vehicle_wide;}
std::string_view consent_prompt(Consent c) noexcept{
    switch(c){
        case Consent::read:return "Type yes:";
        case Consent::archive:return "Type READ ARCHIVE:";
        case Consent::maintenance:return "Type AUTHORIZE MAINTENANCE:";
        case Consent::vehicle_wide:return "Type AUTHORIZE VEHICLE WIDE:";
        default:return {};
    }
}
std::string_view consent_response(Consent c) noexcept{
    switch(c){
        case Consent::read:return "yes\n";
        case Consent::archive:return "READ ARCHIVE\n";
        case Consent::maintenance:return "AUTHORIZE MAINTENANCE\n";
        case Consent::vehicle_wide:return "AUTHORIZE VEHICLE WIDE\n";
        default:return {};
    }
}
Invocation prepare(const Operation& supplied,const Values& values){
    const auto& ops=operations();
    const auto found=std::find_if(ops.begin(),ops.end(),[&](const Operation& o){return o.id==supplied.id;});
    require(found!=ops.end(),"Commande non autorisée");
    const auto& op=*found;
    Invocation invocation{op.command,{op.command},op.physical,op.confirmation};
    for(const auto& [k,v]:values){
        (void)v;require(std::any_of(op.fields.begin(),op.fields.end(),[&](const Field& a){return a.key==k;}),"Champ inattendu");
    }
    std::map<std::string,unsigned> ids;
    std::set<std::filesystem::path> paths;
    std::vector<std::filesystem::path> input_paths;
    unsigned selected_count=0,cycle_count=30,elm_profile=0;
    unsigned network_window=1500,network_budget=180000;
    std::set<unsigned> legacy_set;
    for(const auto& field:op.fields){
        const auto it=values.find(field.key);
        const std::string value=it==values.end()?"":it->second;
        if(field.kind==K::check){
            require(value.empty()||value=="true"||value=="false","Case à cocher invalide");
            if(value=="true"&&!field.flag.empty())invocation.args.push_back(field.flag);
            continue;
        }
        if(value.empty()){
            require(!field.required,"Champ requis : "+field.label);
            if(op.id=="knowledge-query-vehicle"&&field.key=="engine"){invocation.args.emplace_back("-");continue;}
            // These positional CLI arguments use "-" only as a generated
            // absence sentinel. Never allow it in a non-empty VIN field.
            if(op.id=="inspect-historical-can-plan"&&field.key=="vin"){
                const auto format=values.find("order");
                require(format!=values.end()&&format->second=="socketcan",
                    "VIN indépendant requis pour les formats historical et android");
                invocation.args.emplace_back("-");
            }else if(field.flag.empty()&&
                ((op.id=="inspect-can-maintenance-history"&&field.key=="baseline")||
                 (op.id=="inspect-legacy-maintenance-evidence"&&(field.key=="baseline"||field.key=="intent"))))
                invocation.args.emplace_back("-");
            continue;
        }
        require(clean(value),"Valeur invalide : "+field.label);
        if(field.key=="dtc"){
            auto q=value;for(auto& c:q)if(c>='a'&&c<='z')c=static_cast<char>(c-'a'+'A');
            const std::set<std::string> fuel_topics{"FLEXFUEL","PID:01:03","PID:01:04","PID:01:05","PID:01:06","PID:01:07","PID:01:08","PID:01:09","PID:01:0C","PID:01:51","PID:01:52"};
            require(fuel_topics.contains(q)||(q.size()==5&&std::string_view("PBCU").find(q[0])!=std::string_view::npos&&q[1]>='0'&&q[1]<='3'&&
                std::all_of(q.begin()+2,q.end(),[](char c){return (c>='0'&&c<='9')||(c>='A'&&c<='F');})),"DTC ou sujet FlexFuel/PID invalide");
        }
        if(field.kind==K::vin)require(value.size()==17&&j1979_can_valid_vin(value.c_str()),"VIN invalide");
        else if(field.kind==K::text){
            if(field.key=="baud")require(value=="auto"||value=="250000"||value=="500000",
                "Débit CAN auto, 250000 ou 500000 requis");
            if(field.key=="mid"){
                const auto n=parse(value,16,1,255,"MID invalide");
                require(value.size()==2&&n%32!=0,"MID de test sur deux chiffres requis, hors bitmap");
            }
            if(field.key=="info-type"){
                const auto n=parse(value,16,1,255,"InfoType invalide");
                require(value.size()==2&&(n==2||n==4||n==6||n==8||n==10||n==11||n==13||n==15),
                    "InfoType de données pris en charge requis");
            }
            if(field.key=="operation")require(value=="clear"||value=="evap","Opération clear ou evap requise");
            if(field.key=="journal-name")require(value.size()<=96&&value!="."&&value!=".."&&
                value!=".maintenance.lock"&&value!="RECOVERY_REQUIRED"&&
                std::all_of(value.begin(),value.end(),[](char c){
                    return (c>='a'&&c<='z')||(c>='A'&&c<='Z')||(c>='0'&&c<='9')||c=='-'||c=='_'||c=='.';
                }),"Nom de journal simple requis");
            if(field.key=="order")require(value=="historical"||value=="android"||value=="socketcan",
                "Format historical, android ou socketcan requis");
            if(field.key=="interface")require(j1979_isotp_valid_interface(value.c_str()),"Interface SocketCAN invalide");
            if(field.key=="port")require(value.starts_with("/dev/"),"Port série local /dev requis");
            if(field.key=="catalogue-kind")require(op.id=="inspect-catalogue"?
                (value=="live"||value=="freeze"):(value=="cl1"||value=="cf1"||value=="llr1"||value=="lj1"||value=="scj1"||value=="ecp1"||value=="report"||value=="historical-can"||value=="historical-legacy"),"Type de catalogue ou capture invalide");
            if(field.key=="pin")require(value.size()==64&&std::all_of(value.begin(),value.end(),[](char c){
                return (c>='0'&&c<='9')||(c>='a'&&c<='f');
            }),"SHA-256 indépendant requis");
        }else if(field.kind==K::can_id){
            ids[field.key]=parse(value,16,0,0x1fffffff,"Identifiant CAN invalide");
            if(field.key=="source"||field.key=="engine-source")require(value.size()==2&&ids.at(field.key)>0&&ids.at(field.key)<255&&ids.at(field.key)!=0xf1,"Source legacy invalide");
        }else if(field.kind==K::decimal||field.kind==K::protocol||field.kind==K::profile){
            const auto n=parse(value,10,field.kind==K::protocol?1:field.kind==K::profile?6:field.minimum,
                field.kind==K::protocol?5:field.kind==K::profile?9:field.maximum,"Valeur numérique hors limites");
            if(field.key=="baud"&&(op.id=="can-mode08-inventory"||op.id=="can-pid-inventory"||op.id=="can-mode06-campaign"||op.id=="can-mode06-read"||op.id=="can-mode06-discover"||op.id=="can-mode09-discover"||op.id=="can-mode09-campaign"||op.id=="can-mode09-read"))
                require(n==250000||n==500000,"Débit CAN 250000 ou 500000 requis");
            if(field.key=="baud"&&op.id=="capture-can-passive")require(n==33333||n==250000||n==500000,"Débit 33333, 250000 ou 500000 requis");
            if(field.key=="cycles")cycle_count=n;
            if(field.key=="profile")elm_profile=n;
            if(field.key=="window")network_window=n;
            if(field.key=="budget")network_budget=n;
        }else if(field.kind==K::legacy_sources){
            const auto tokens=words(value);
            require(!tokens.empty()&&tokens.size()<=32,"Liste de sources legacy vide ou trop longue");
            for(const auto& token:tokens){
                const auto n=parse(token,16,1,254,"Source legacy invalide");
                require(token.size()==2&&n!=0xf1&&legacy_set.insert(n).second,"Source legacy invalide ou dupliquée");
                invocation.args.push_back(field.flag);invocation.args.push_back(token);
            }
            continue;
        }else if(field.kind==K::pids||field.kind==K::frames||field.kind==K::can_ids){
            const auto tokens=words(value);std::set<unsigned> seen;
            require(!tokens.empty()&&tokens.size()<=(field.kind==K::frames?8u:32u),"Liste vide ou trop longue");
            for(const auto& token:tokens){
                const auto n=parse(token,16,field.kind==K::pids?1:0,field.kind==K::can_ids?0x1fffffffu:255u,"Élément hexadécimal invalide");
                require(seen.insert(n).second,"Élément dupliqué");
                if(field.kind==K::pids)require(n%32!=0&&(!(op.id.find("freeze")!=std::string::npos)||n!=2),"Un PID de données est requis, sans bitmap ni déclencheur Mode 02");
                if(field.kind==K::can_ids){
                    const bool ext=values.contains("extended")&&values.at("extended")=="true";
                    require(cd::network::response_pair(n,ext).has_value(),
                        "Réponse CAN hors famille sélectionnée");
                }
                if(field.kind!=K::can_ids&&token.size()==1){invocation.args.push_back(field.flag);invocation.args.push_back("0"+token);}
                else{invocation.args.push_back(field.flag);invocation.args.push_back(token);}
            }
            if(field.kind==K::pids)selected_count=static_cast<unsigned>(tokens.size());
            continue;
        }else if(is_path(field.kind)){
            namespace fs=std::filesystem;
            std::error_code ec;
            const auto path=normalized_destination(value);
            auto status=fs::symlink_status(path,ec);
            const bool input=field.kind==K::input_file||field.kind==K::existing_directory;
            if(input){
                require(!ec&&(field.kind==K::input_file?fs::is_regular_file(status):fs::is_directory(status)),"Entrée locale régulière requise");
            }else{
                require((!ec&&!fs::exists(status))||ec==std::errc::no_such_file_or_directory,"La destination existe déjà");
                ec.clear();require(fs::is_directory(path.parent_path(),ec)&&!ec,"Répertoire parent inexistant");
            }
            reserve_path(paths,input_paths,path,input);
            if(!field.flag.empty())invocation.args.push_back(field.flag);
            invocation.args.push_back(path.string());continue;
        }
        if(!field.flag.empty())invocation.args.push_back(field.flag);
        invocation.args.push_back(value);
    }
    if(op.id=="can-network")
        require(network_budget>=network_window,"Le budget global doit couvrir la fenêtre de découverte");
    if(op.id=="can-scan"||op.id=="can-network"){
        const auto journal_field=op.id=="can-scan"?"journal":"directory";
        const auto given=[&](std::string_view key){
            const auto it=values.find(key);
            return it!=values.end()&&!it->second.empty();
        };
        const auto discovery=values.find("discover-vin");
        const bool discovering=discovery!=values.end()&&discovery->second=="true";
        require(discovering?!given("vin"):(given("vin")&&given(journal_field)),
            "Fournir VIN et destination de journal SCJ, ou activer la découverte VIN avec journal facultatif");
    }
    if(op.id=="inspect-scj"||op.id=="recover-scj"||op.id=="verify-scj"||op.id=="verify-network"){
        const auto v=values.find("vin");
        const bool given=v!=values.end()&&!v->second.empty();
        const bool raw=values.contains("discover-vin")&&values.at("discover-vin")=="true";
        require(raw!=given,"Indiquer le VIN indépendant ou sélectionner explicitement le journal sans VIN de référence");
    }
    if(op.id=="can-physical-scan"){
        const auto given=[&](std::string_view key){
            const auto it=values.find(key);return it!=values.end()&&!it->second.empty();
        };
        const bool discovering=values.contains("discover-vin")&&values.at("discover-vin")=="true";
        require(discovering!=given("vin"),
            "Fournir un VIN ou confirmer explicitement la découverte VIN sans référence");
    }
    if(op.id=="legacy-scan"){
        const auto option=[&](std::string_view key){
            const auto it=values.find(key);
            return it==values.end()?std::string_view{}:std::string_view(it->second);
        };
        const bool anonymous=option("anonymous")=="true";
        const bool selected_unbound=option("without-vin")=="true";
        if(anonymous)
            require(!selected_unbound&&option("source").empty()&&option("vin").empty()&&option("capture").empty(),
                "Sans en-têtes : laisser source, VIN et capture vides et désactiver le mode source sans VIN");
        else{
            require(!option("source").empty(),"Source requise, sauf en lecture sans en-têtes");
            require(selected_unbound?(option("vin").empty()&&option("capture").empty()):
                (!option("vin").empty()&&!option("capture").empty()),
                "Fournir VIN et capture LSR, ou cocher la lecture sans VIN et laisser ces deux champs vides");
        }
    }
    if(op.id=="can-pid-inventory"||op.id=="elm-pid-inventory"){
        const auto frame=values.find("freeze-frame");
        const bool has_frame=frame!=values.end()&&!frame->second.empty();
        require(has_frame==(values.at("mode")=="2"),"Numéro de trame obligatoire uniquement en Mode 02");
    }
    if(ids.contains("tx")&&ids.contains("rx"))
        require(j1979_can_physical_pair(ids.at("tx"),ids.at("rx")),"Paire CAN physique invalide");
    if(elm_profile&&ids.contains("tx"))
        require((elm_profile==7||elm_profile==9)==(ids.at("tx")>0x7ffu),"Profil ELM et adressage CAN incompatibles");
    require(selected_count*cycle_count<=10000,"Nombre total d’échantillons supérieur à 10 000");
    // The legacy engine creates a sidecar journal from the capture path.
    // Reserve that destination at admission as well, including broken links.
    if(op.physical&&((op.id=="legacy-scan"&&values.contains("capture")&&!values.at("capture").empty())||
        op.id=="legacy-live"||op.id=="legacy-freeze")){
        namespace fs=std::filesystem;
        std::error_code ec;
        const auto capture_path=normalized_destination(values.at("capture"));
        auto journal_path=fs::path(capture_path.string()+".lj");
        require(!paths.contains(journal_path),"Le journal legacy implicite doit être distinct des autres sorties");
        auto status=fs::symlink_status(journal_path,ec);
        require((!ec&&!fs::exists(status))||ec==std::errc::no_such_file_or_directory,
                "Le journal legacy implicite existe déjà");
    }
    if(ids.contains("tx")&&ids.contains("rx")&&std::any_of(op.fields.begin(),op.fields.end(),[](const Field& a){return a.key=="extended";})){
        const bool extended=values.contains("extended")&&values.at("extended")=="true";
        require(extended==(ids.at("tx")>0x7ff),"Adressage 11/29 bits incohérent");
    }
    if(op.id=="project-live-evidence"||op.id=="csv-live-evidence"||op.id=="verify-live-evidence"||op.id=="verify-live-evidence-csv"||op.id=="csv-raw-live"||op.id=="verify-raw-live"){
        unsigned sources=0;bool ecp=false;
        for(const auto* name:{"scj","ecp","cl1","report"}){
            const auto it=values.find(name);
            if(it!=values.end()&&!it->second.empty()){++sources;ecp=std::string_view(name)=="ecp";}
        }
        const auto selected=values.find("profile");
        const bool has_profile=selected!=values.end()&&!selected->second.empty();
        require(sources==1&&ecp==has_profile,"Une seule preuve originale ; profil ELM obligatoire uniquement pour ECP");
    }
    if(op.id=="project-catalogue"||op.id=="verify-catalogue"||op.id=="csv-catalogue"||op.id=="verify-catalogue-csv"){
        const auto present=[&](std::string_view key){
            const auto it=values.find(key);return it!=values.end()&&!it->second.empty();
        };
        const bool legacy=values.at("catalogue-kind")=="llr1"||values.at("catalogue-kind")=="lj1"||
            values.at("catalogue-kind")=="historical-legacy";
        require(present("protocol")==legacy&&present("source")==legacy,
            "Protocole et source requis pour une capture ou un rapport legacy");
        const bool ecp=values.at("catalogue-kind")=="ecp1";
        const bool can=ecp||values.at("catalogue-kind")=="scj1"||values.at("catalogue-kind")=="report"||
            values.at("catalogue-kind")=="historical-can";
        require(present("tx")==can&&present("rx")==can&&present("profile")==ecp,
            "Paire CAN indépendante pour SCJ/ECP/rapport ; profil ELM uniquement pour ECP");
    }
    if(op.id=="compare-native-live"){
        unsigned sources=0;
        bool ecp=false;
        for(const auto* key:{"report","second-report","cl1","second-cl1","scj","second-scj","ecp","second-ecp"}){
            const auto it=values.find(key);
            if(it!=values.end()&&!it->second.empty()){
                ++sources;ecp=ecp||std::string_view(key).ends_with("ecp");
            }
        }
        const auto p=values.find("profile");
        require(sources>=2&&ecp==(p!=values.end()&&!p->second.empty()),
            "Deux preuves au minimum ; profil ELM requis uniquement pour ECP");
    }
    if(op.id=="can-live"||op.id=="elm-live"){
        const auto raw_mode=values.find("raw"),numeric=values.find("numeric-output");
        require(raw_mode==values.end()||raw_mode->second!="true"||numeric==values.end()||numeric->second.empty(),
            "Le mode brut interdit la projection numérique");
    }
    if(op.id=="elm-live"){
        const auto given=[&](std::string_view key){
            const auto it=values.find(key);return it!=values.end()&&!it->second.empty();
        };
        require(!(given("numeric-output")||given("csv-output"))||given("native-output"),
            "Rapport brut natif requis pour les exports numériques");
        require(!given("native-output")||(given("campaign")&&given("adapter")),
            "Capture ECP et journal EJR requis pour le rapport brut natif");
    }
    const auto consent=consent_for(op);
    if(consent==Consent::maintenance||consent==Consent::archive){
        const auto tx_id=ids.at("tx"),rx_id=ids.at("rx");
        require((tx_id==0x7e0&&rx_id==0x7e8)||(tx_id==0x18da10f1&&rx_id==0x18daf110),
            "ECM primaire requis pour ce périmètre");
    }
    if(consent==Consent::vehicle_wide)
        require(legacy_set.contains(ids.at("engine-source")),"Source moteur requise dans la liste documentée");
    if(op.id=="usb-maintenance"){
        const auto marker=std::filesystem::path(normalized_destination(values.at("output")).string()+".pending.json");
        require(!paths.contains(marker),"Le marqueur USB implicite doit être distinct des autres preuves");
        std::error_code ec;
        const auto status=std::filesystem::symlink_status(marker,ec);
        require((!ec&&!std::filesystem::exists(status))||ec==std::errc::no_such_file_or_directory,
            "Le marqueur de maintenance USB existe déjà ; examiner les preuves avant toute nouvelle opération");
    }
    if(op.id=="can-maintenance"||op.id=="elm-maintenance"){
        namespace fs=std::filesystem;
        const auto folder=normalized_destination(values.at("directory"));
        struct stat st{};
        require(!lstat(folder.c_str(),&st)&&S_ISDIR(st.st_mode)&&st.st_uid==geteuid()&&!(st.st_mode&077),
            "Répertoire privé appartenant à l’utilisateur requis");
        const auto name=folder/values.at("journal-name");
        for(const auto& reserved:{name,folder/"RECOVERY_REQUIRED",folder/".maintenance.lock"}){
            require(!paths.contains(reserved),"Destination réservée au journal de maintenance");
            std::error_code ec;
            const auto status=fs::symlink_status(reserved,ec);
            require((!ec&&!fs::exists(status))||ec==std::errc::no_such_file_or_directory,
                "Journal ou marqueur de maintenance déjà présent");
        }
    }
    if(op.id=="gm-flexfuel-vat"){
        invocation.args.insert(invocation.args.end(),{"--tx","7E0","--rx","7E8","--flexfuel-candidates"});
    }
    if(op.physical)invocation.args.push_back(op.confirmation);
    if(mutating(consent))invocation.args.push_back("--acknowledge-maintenance-warning");
    return invocation;
}
std::string preview(const Invocation& invocation){
    std::string result="camarodiag-native";
    for(const auto& a:invocation.args){result+=' ';result+=shell_display_quote(a);}
    return result;
}
}
