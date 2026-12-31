#include "j1979_mode08_definition.hpp"
#include "gds_calibration_history_preview.hpp"
#include "gmlan_envelope_preview.hpp"
#include "firmware_usb_serial.hpp"
#include "j1979_desktop_commands.hpp"
#include "j1979_socketcan_bitrate.hpp"
#include <QSignalBlocker>
#include "j1979_desktop_process.hpp"
#include "j1979_monitor_availability.hpp"
#include "j1979_monitor_scaling.h"
#include <QApplication>
#include <QProcess>
#include <QLocale>
#include <QDialog>
#include <QCheckBox>
#include <QCloseEvent>
#include <QComboBox>
#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QFileDialog>
#include <QFileInfo>
#include <QFormLayout>
#include <QFont>
#include <QTextDocument>
#include <QGroupBox>
#include <QHBoxLayout>
#include <QHeaderView>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QLabel>
#include <QLineEdit>
#include <QMainWindow>
#include <QMessageBox>
#include <QPlainTextEdit>
#include <QPushButton>
#include <QScrollArea>
#include <QSplitter>
#include <QTabWidget>
#include <QTextCursor>
#include <QTimer>
#include <QTreeWidget>
#include <QVBoxLayout>
#include <algorithm>
#include <functional>
#include <map>
#include <stdexcept>
#include <unistd.h>
#include <cstdio>
namespace {
using cd::desktop::Field;
using cd::desktop::FieldKind;
using cd::desktop::Operation;
using cd::desktop::Values;
QString q(std::string_view s){return QString::fromUtf8(s.data(),static_cast<qsizetype>(s.size()));}
std::string u(const QString& s){const auto b=s.toUtf8();return {b.constData(),static_cast<std::size_t>(b.size())};}
constexpr qsizetype preview_limit=4*1024*1024;

QWidget* gds_history_panel(){
    auto* panel=new QWidget;
    panel->setObjectName("gdsHistoryPanel");
    auto* grid=new QVBoxLayout(panel);
    const bool fr=QLocale().language()==QLocale::French;
    auto tr=[fr](const char* f,const char* e){return QString::fromUtf8(fr?f:e);};
    auto* notice=new QLabel(tr("Aperçu hors ligne : corps historique de 92 octets ou message GMLAN TX/RX déjà réassemblé (sans en-tête CAN ni ISO-TP). Aucune requête ECU.",
        "Offline preview: 92-byte history body or previously assembled TX/RX GMLAN message (without CAN or ISO-TP framing). No ECU request."));
    notice->setWordWrap(true);grid->addWidget(notice);
    auto* mode=new QComboBox;
    mode->setObjectName("gdsHistoryInputMode");
    mode->addItem(tr("Corps historique (92 octets)","History body (92 bytes)"),"history");
    mode->addItem("GMLAN TX","tx");mode->addItem("GMLAN RX","rx");
    mode->addItem(tr("Comparer TX / RX","Compare TX / RX"),"pair");
    grid->addWidget(mode);
    auto* input=new QPlainTextEdit;
    input->setObjectName("gdsHistoryInput");
    input->setPlaceholderText(tr("Données hexadécimales","Hexadecimal data"));
    input->setMaximumHeight(120);grid->addWidget(input);
    auto* secondInput=new QPlainTextEdit;
    secondInput->setObjectName("gdsHistorySecondInput");
    secondInput->setPlaceholderText(tr("Second historique facultatif (92 octets hexadécimaux)",
        "Optional second history (92 hex bytes)"));
    secondInput->setMaximumHeight(85);grid->addWidget(secondInput);
    auto* form=new QFormLayout;
    auto* layout=new QComboBox;
    layout->setObjectName("gdsHistoryLayout");
    layout->addItem(tr("Compteur par emplacement","Per-slot counter"),"per-slot");
    layout->addItem(tr("Compteur global","Global event count"),"global");
    layout->setCurrentIndex(-1);
    auto* order=new QComboBox;
    order->setObjectName("gdsHistoryOrder");
    order->addItem("Big-endian","be");order->addItem("Little-endian","le");
    order->setCurrentIndex(-1);
    form->addRow(tr("Format candidat","Candidate layout"),layout);
    form->addRow(tr("Ordre des octets","Byte order"),order);grid->addLayout(form);
    auto* button=new QPushButton(tr("Analyser hors ligne","Preview offline"));
    button->setObjectName("gdsHistoryPreview");
    button->setEnabled(false);grid->addWidget(button);
    auto* status=new QLabel;status->setWordWrap(true);grid->addWidget(status);
    auto* result=new QPlainTextEdit;result->setObjectName("gdsHistoryResult");result->setReadOnly(true);
    result->setLineWrapMode(QPlainTextEdit::NoWrap);grid->addWidget(result,1);
    const auto reset=[=]{
        result->clear();status->clear();
        const auto text=input->toPlainText();
        const bool history=mode->currentIndex()==0;
        const qsizetype limit=history?1024:16384;
        const bool pair=mode->currentIndex()==3;
        layout->setEnabled(history);order->setEnabled(history);secondInput->setEnabled(history||pair);
        secondInput->setPlaceholderText(pair?tr("Réponse RX assemblée","Assembled RX response"):tr("Second historique facultatif (92 octets hexadécimaux)","Optional second history (92 hex bytes)"));
        const auto second=secondInput->toPlainText();
        button->setText(pair||(history&&!second.isEmpty())?tr("Comparer hors ligne","Compare offline"):tr("Analyser hors ligne","Preview offline"));
        button->setEnabled(mode->currentIndex()>=0&&!text.isEmpty()&&text.size()<=limit&&
            (!history||(layout->currentIndex()>=0&&order->currentIndex()>=0&&second.size()<=1024))&&
            (!pair||(!second.isEmpty()&&second.size()<=16384)));
        if(text.size()>limit||(history&&second.size()>1024))status->setText(tr("Entrée trop longue.","Input too long."));
    };
    QObject::connect(input,&QPlainTextEdit::textChanged,panel,reset);
    QObject::connect(secondInput,&QPlainTextEdit::textChanged,panel,reset);
    QObject::connect(mode,&QComboBox::currentIndexChanged,panel,reset);
    QObject::connect(layout,&QComboBox::currentIndexChanged,panel,reset);
    QObject::connect(order,&QComboBox::currentIndexChanged,panel,reset);
    QObject::connect(button,&QPushButton::clicked,panel,[=]{
        result->clear();
        const auto text=input->toPlainText();
        if(mode->currentIndex()<0)return;
        if(mode->currentIndex()==3){
            const auto response=secondInput->toPlainText();
            if(text.size()>16384||response.size()>16384)return;
            const auto comparison=cd::gmlan_envelope::compare(u(text),u(response));
            if(!comparison){status->setText(tr("Messages hexadécimaux invalides.","Invalid hexadecimal messages."));return;}
            status->setText(tr("Comparaison de forme seulement : aucun bus, route ou échange ECU vérifié.",
                "Shape comparison only: no verified bus, route or ECU exchange."));
            result->setPlainText(QString::fromUtf8(QJsonDocument::fromJson(QByteArray::fromStdString(cd::gmlan_envelope::comparison_json(*comparison))).toJson(QJsonDocument::Indented)));
            return;
        }
        if(mode->currentIndex()!=0){
            if(text.size()>16384)return;
            const auto envelope=cd::gmlan_envelope::decode(u(mode->currentData().toString()),u(text));
            if(!envelope){status->setText(tr("Message hexadécimal invalide.","Invalid hexadecimal message."));return;}
            status->setText(tr("Classification candidate uniquement — aucune association requête/réponse ni validation véhicule.",
                "Candidate classification only — no request/reply pairing or vehicle verification."));
            result->setPlainText(QString::fromUtf8(QJsonDocument::fromJson(QByteArray::fromStdString(cd::gmlan_envelope::json(*envelope))).toJson(QJsonDocument::Indented)));
            return;
        }
        if(text.size()>1024||layout->currentIndex()<0||order->currentIndex()<0)return;
        const auto preview=cd::gds_history::decode(u(text),u(layout->currentData().toString()),u(order->currentData().toString()));
        if(!preview){status->setText(tr("Entrée invalide : exactement 92 octets hexadécimaux.","Invalid input: exactly 92 hexadecimal bytes."));return;}
        const auto second=secondInput->toPlainText();
        if(second.isEmpty()){
            status->setText(tr("Interprétation candidate — non validée sur véhicule.","Candidate interpretation — not vehicle verified."));
            result->setPlainText(QString::fromUtf8(QJsonDocument::fromJson(QByteArray::fromStdString(cd::gds_history::json(*preview))).toJson(QJsonDocument::Indented)));
        }else{
            const auto other=cd::gds_history::decode(u(second),u(layout->currentData().toString()),u(order->currentData().toString()));
            const auto comparison=other?cd::gds_history::compare(*preview,*other):std::nullopt;
            if(!comparison){status->setText(tr("Second buffer invalide : exactement 92 octets.","Invalid second buffer: exactly 92 bytes."));return;}
            status->setText(tr("Comparaison de deux historiques candidats, sans chronologie ECU vérifiée.",
                "Comparing two candidate histories; ECU chronology unverified."));
            result->setPlainText(QString::fromUtf8(QJsonDocument::fromJson(QByteArray::fromStdString(cd::gds_history::comparison_json(*comparison))).toJson(QJsonDocument::Indented)));
        }
    });
    return panel;
}
// Stop child processes while the derived widget and its state still exist.
// QObject destroys children after derived members have been destroyed; a
// QProcess destructor can otherwise emit finished/error into dangling state.
void stop_child(QProcess* child,QObject* receiver)noexcept{
    if(!child)return;
    QObject::disconnect(child,nullptr,receiver,nullptr);
    if(child->state()!=QProcess::NotRunning){
        child->kill();
        child->waitForFinished(3000);
    }
}
// Local binary analysis uses the same native CLI as headless Linux.
// Keep file reading off the UI thread; never pass paths through a shell.
// Offline VAT process: a fixed argument vector, never a shell or vehicle
// connection. Keep the bounded report private in this view.
class VatNumericPanel final:public QWidget {
    static constexpr qsizetype max_output=16*1024*1024;
    QProcess* process_{};
    QLineEdit* path_{};
    QPushButton *choose_{},*inspect_{},*cancel_{};
    QPlainTextEdit* output_{};
    QLabel* status_{};
    QByteArray bytes_;
    QString executable_;
    bool running_{},cancelled_{},overflow_{};
    QString t(const char* fr,const char* en)const{
        return QString::fromUtf8(QLocale().language()==QLocale::French?fr:en);
    }
    void controls(){
        choose_->setEnabled(!running_);
        inspect_->setEnabled(!running_&&!path_->text().isEmpty());
        cancel_->setEnabled(running_&&!cancelled_);
    }
    void consume(){
        const auto chunk=process_->readAllStandardOutput();
        if(overflow_||chunk.size()>max_output-bytes_.size()){
            overflow_=true;bytes_.clear();process_->kill();return;
        }
        bytes_.append(chunk);
    }
    void finish(int code,QProcess::ExitStatus exit){
        if(!running_)return;
        consume();running_=false;controls();
        if(cancelled_||overflow_||code!=0||exit!=QProcess::NormalExit){
            status_->setText(t("Analyse annulée, incomplète ou fichier non reconnu.","Inspection cancelled, incomplete or unrecognized file."));
            bytes_.clear();return;
        }
        QJsonParseError error{};
        const auto document=QJsonDocument::fromJson(bytes_,&error);
        const auto obj=document.object();
        if(error.error!=QJsonParseError::NoError||
            obj.value("schema").toString()!="camarodiag-vat-local-numeric-v1"||
            !obj.value("permitsTransmission").isBool()||obj.value("permitsTransmission").toBool()||
            !obj.value("vehicleApplicabilityVerified").isBool()||obj.value("vehicleApplicabilityVerified").toBool()||
            !obj.value("rows").isArray()||obj.value("rows").toArray().size()>2048){
            status_->setText(t("Rapport local invalide.","Invalid local report."));bytes_.clear();return;
        }
        const auto pretty=document.toJson(QJsonDocument::Indented);
        if(pretty.size()>max_output){
            status_->setText(t("Rapport trop volumineux pour cet aperçu.","Report exceeds preview limit."));
            bytes_.clear();return;
        }
        output_->setPlainText(QString::fromUtf8(pretty));
        status_->setText(obj.value("truncated").toBool()
            ?t("Extraction locale partielle : limite atteinte. Aucune qualification véhicule.","Partial local extraction: limit reached. No vehicle qualification.")
            :t("Extraction documentaire terminée. Aucun identifiant d’écriture qualifié.","Documentary extraction complete. No qualified write identifier."));
        bytes_.clear();
    }
public:
    ~VatNumericPanel()override{stop_child(process_,this);}
    explicit VatNumericPanel(QString executable):executable_(std::move(executable)){
        setObjectName("vatNumericPanel");
        auto* layout=new QVBoxLayout(this);
        auto* notice=new QLabel(t("Ouvrez une archive GM ZIP ou vatbin.bin. Les objets ECM/HVAC et leurs champs numériques sont des candidats documentaires uniquement.",
            "Open a GM ZIP or vatbin.bin. ECM/HVAC objects and numeric fields are documentary candidates only."));
        notice->setWordWrap(true);layout->addWidget(notice);
        path_=new QLineEdit;path_->setReadOnly(true);path_->setObjectName("vatNumericPath");
        choose_=new QPushButton(t("Ouvrir une archive…","Open archive…"));
        auto* source=new QHBoxLayout;source->addWidget(path_,1);source->addWidget(choose_);layout->addLayout(source);
        inspect_=new QPushButton(t("Analyser VAT hors ligne","Inspect VAT offline"));inspect_->setObjectName("vatNumericInspect");
        cancel_=new QPushButton(t("Annuler","Cancel"));cancel_->setObjectName("vatNumericCancel");
        auto* buttons=new QHBoxLayout;buttons->addWidget(inspect_);buttons->addWidget(cancel_);layout->addLayout(buttons);
        status_=new QLabel;status_->setWordWrap(true);layout->addWidget(status_);
        output_=new QPlainTextEdit;output_->setReadOnly(true);output_->setLineWrapMode(QPlainTextEdit::NoWrap);
        output_->setObjectName("vatNumericOutput");layout->addWidget(output_,1);
        process_=new QProcess(this);process_->setProcessChannelMode(QProcess::SeparateChannels);controls();
        connect(choose_,&QPushButton::clicked,this,[this]{
            if(running_)return;
            const auto path=QFileDialog::getOpenFileName(this,t("Choisir une archive GM","Select GM archive"),{},
                t("GM VAT (*.zip *.bin);;Tous les fichiers (*)","GM VAT (*.zip *.bin);;All files (*)"));
            if(path.isEmpty())return;
            path_->setText(path);output_->clear();status_->clear();controls();
        });
        connect(inspect_,&QPushButton::clicked,this,[this]{
            if(running_||path_->text().isEmpty())return;
            running_=true;cancelled_=overflow_=false;bytes_.clear();output_->clear();controls();
            status_->setText(t("Analyse locale…","Local inspection…"));
            process_->start(executable_,{"--inspect-vat-numeric",path_->text()});
        });
        connect(cancel_,&QPushButton::clicked,this,[this]{
            if(!running_) return;
            cancelled_=true;
            controls();
            process_->kill();
        });
        connect(process_,&QProcess::readyReadStandardOutput,this,[this]{consume();});
        connect(process_,&QProcess::readyReadStandardError,this,[this]{(void)process_->readAllStandardError();});
        connect(process_,qOverload<int,QProcess::ExitStatus>(&QProcess::finished),this,
            [this](int code,QProcess::ExitStatus exit){finish(code,exit);});
        connect(process_,&QProcess::errorOccurred,this,[this](QProcess::ProcessError error){
            if(error==QProcess::FailedToStart){running_=false;bytes_.clear();controls();status_->setText(t("Moteur local indisponible.","Local engine unavailable."));}
        });
    }
};
class FlexFuelCrossOsPanel final:public QWidget {
    QProcess* process_{};
    QLineEdit *first_{},*second_{};
    QPushButton *chooseFirst_{},*chooseSecond_{},*compare_{},*cancel_{};
    QPlainTextEdit* result_{};
    QLabel* status_{};
    QByteArray output_;
    QString executable_;
    bool running_{};
    QString tr2(const char* fr,const char* en)const{
        return QString::fromUtf8(QLocale().language()==QLocale::French?fr:en);
    }
    void controls(){
        chooseFirst_->setEnabled(!running_);chooseSecond_->setEnabled(!running_);
        compare_->setEnabled(!running_&&!first_->text().isEmpty()&&!second_->text().isEmpty()&&first_->text()!=second_->text());
        cancel_->setEnabled(running_);
    }
    void consume(){
        const auto bytes=process_->readAllStandardOutput();
        if(bytes.size()>65536-output_.size()){output_.resize(65537);process_->kill();return;}
        output_.append(bytes);
    }
    void finish(int code,QProcess::ExitStatus exit){
        if(!running_)return;
        consume();running_=false;controls();
        const auto doc=QJsonDocument::fromJson(output_);
        const auto obj=doc.object();
        if(code!=0||exit!=QProcess::NormalExit||output_.size()>65536||
           obj.value("schema").toString()!="camarodiag-flexfuel-cross-os-anchors-v1"||
           !obj.value("executionAuthorized").isBool()||obj.value("executionAuthorized").toBool()||
           !obj.value("semanticIdentityVerified").isBool()||obj.value("semanticIdentityVerified").toBool()){
            status_->setText(tr2("Comparaison interrompue, fichiers illisibles ou paire non reconnue.",
                "Comparison interrupted, unreadable files or unrecognized pair."));return;
        }
        status_->setText(tr2("Comparaison structurelle terminée. Aucune activation ni définition OBD prouvée.",
            "Structural comparison complete. No activation or OBD definition established."));
        result_->setPlainText(QString::fromUtf8(doc.toJson(QJsonDocument::Indented)));
    }
public:
    ~FlexFuelCrossOsPanel()override{stop_child(process_,this);}
    explicit FlexFuelCrossOsPanel(QString executable):executable_(std::move(executable)){
        setObjectName("flexFuelCrossOsPanel");
        auto* layout=new QVBoxLayout(this);
        auto* notice=new QLabel(tr2("Comparez un BIN 2012 (OS 12648907) et un BIN compatible de 2013 à 2015. Analyse locale uniquement, sans écriture ECU.",
            "Compare a 2012 BIN (OS 12648907) with a recognized 2013–2015 BIN. Local analysis only, no ECU write."));
        notice->setWordWrap(true);layout->addWidget(notice);
        first_=new QLineEdit;second_=new QLineEdit;
        first_->setReadOnly(true);second_->setReadOnly(true);
        chooseFirst_=new QPushButton(tr2("Premier BIN…","First BIN…"));
        chooseSecond_=new QPushButton(tr2("Second BIN…","Second BIN…"));
        auto* row1=new QHBoxLayout;row1->addWidget(first_,1);row1->addWidget(chooseFirst_);layout->addLayout(row1);
        auto* row2=new QHBoxLayout;row2->addWidget(second_,1);row2->addWidget(chooseSecond_);layout->addLayout(row2);
        compare_=new QPushButton(tr2("Comparer les champs FlexFuel","Compare FlexFuel fields"));compare_->setObjectName("flexFuelCrossOsCompare");
        cancel_=new QPushButton(tr2("Annuler","Cancel"));cancel_->setObjectName("flexFuelCrossOsCancel");
        auto* buttons=new QHBoxLayout;buttons->addWidget(compare_);buttons->addWidget(cancel_);layout->addLayout(buttons);
        status_=new QLabel;status_->setWordWrap(true);layout->addWidget(status_);
        result_=new QPlainTextEdit;result_->setReadOnly(true);layout->addWidget(result_,1);
        process_=new QProcess(this);controls();
        const auto pick=[this](QLineEdit* field){
            if(running_)return;
            const auto path=QFileDialog::getOpenFileName(this,tr2("Choisir un fichier BIN","Select a BIN file"),{},tr2("Images binaires (*.bin);;Tous les fichiers (*)","Binary images (*.bin);;All files (*)"));
            if(path.isEmpty())return;
            field->setText(path);result_->clear();status_->clear();controls();
        };
        connect(chooseFirst_,&QPushButton::clicked,this,[this,pick]{pick(first_);});
        connect(chooseSecond_,&QPushButton::clicked,this,[this,pick]{pick(second_);});
        connect(compare_,&QPushButton::clicked,this,[this]{
            if(running_||!compare_->isEnabled())return;
            output_.clear();result_->clear();running_=true;controls();
            status_->setText(tr2("Comparaison locale…","Local comparison…"));
            process_->start(executable_,{"--inspect-flexfuel-cross-os",first_->text(),second_->text()});
        });
        connect(cancel_,&QPushButton::clicked,this,[this]{if(running_)process_->kill();});
        connect(process_,&QProcess::readyReadStandardOutput,this,[this]{consume();});
        connect(process_,&QProcess::readyReadStandardError,this,[this]{process_->readAllStandardError();});
        connect(process_,qOverload<int,QProcess::ExitStatus>(&QProcess::finished),this,[this](int code,QProcess::ExitStatus exit){finish(code,exit);});
        connect(process_,&QProcess::errorOccurred,this,[this](QProcess::ProcessError e){if(e==QProcess::FailedToStart)finish(2,QProcess::CrashExit);});
    }
};
class ReportView final:public QWidget{
    QTreeWidget* tree_{};
    QPlainTextEdit* raw_{};
    QLabel* scope_{};
    unsigned nodes_{};
    bool mode06_{};
    bool mode08_{};
    void add(QTreeWidgetItem* parent,const QString& name,const QJsonValue& value,unsigned depth){
        if(depth>12||nodes_>=5000)return;
        ++nodes_;
        auto* item=parent?new QTreeWidgetItem(parent):new QTreeWidgetItem(tree_);
        item->setText(0,name);
        if(value.isObject()){
            const auto o=value.toObject();
            auto summary=QString("%1 champs").arg(o.size());
            if(parent&&parent->text(0)=="mode08_tid_events"){
                const auto tid=o.value("tid").toInt(-1);
                const auto status=o.value("status").toString();
                if(tid>0&&tid<=255){
                    const bool fr=QLocale().language()==QLocale::French;
                    summary=QString("TID %1 — ").arg(tid,2,16,QChar('0')).toUpper()+status;
                    if(status=="PROVISIONAL_UNVERIFIED"||status=="SPEC_INCOMPLETE")
                        summary+=fr?" — Détecté sur l’ECU — spécification constructeur requise":
                            " — Detected on ECU — manufacturer specification required";
                }
            }
            if(mode06_){
                const auto mid=o.value("monitor_id").toInt(-1);
                const auto tid=o.value("test_id").toInt(-1);
                const auto scale=o.value("unit_scaling_id").toInt(-1);
                if(mid>=0&&mid<=255&&tid>=0&&tid<=255&&scale>=0&&scale<=255){
                    const auto identity=QString::fromLatin1(cd::j1979::test_identity_2011(
                        static_cast<unsigned>(mid),static_cast<unsigned>(tid),static_cast<unsigned>(scale)));
                    if(const auto key=cd::j1979::test_key_2011(static_cast<unsigned>(mid),
                        static_cast<unsigned>(tid),static_cast<unsigned>(scale)))
                        summary+=" — "+q(*key);
                    else if(identity=="STANDARD_UNMATCHED")
                        summary+=" [2011 TID/UASID unmatched]";
                    summary+=" ["+QString::fromLatin1(cd::j1979::test_namespace(static_cast<unsigned>(tid)))+"]";
                    summary+=" [TEST_IDENTITY_2011="+identity+"]";
                    if(const auto gm=cd::j1979::gm_monitor_candidate(static_cast<unsigned>(mid),
                        static_cast<unsigned>(tid),static_cast<unsigned>(scale))){
                        summary+=" — GM rev4 candidate: "+q(gm->key);
                        if(gm->footnote){
                            summary+=QString(" (note %1)").arg(gm->footnote);
                            if(const auto note=cd::j1979::gm_monitor_note(gm->footnote))
                                summary+=" — "+q(note->scope)+": "+q(note->effect);
                        }
                        summary+=" [applicability unverified]";
                    }else if(const auto warning=cd::j1979::gm_pair_warning(
                        static_cast<unsigned>(mid),static_cast<unsigned>(tid))){
                        summary+=" — GM rev4 pair warning: "+q(warning->issue);
                        summary+=QString(" (note %1)").arg(warning->footnote);
                        if(const auto note=cd::j1979::gm_monitor_note(warning->footnote))
                            summary+=" — "+q(note->scope)+": "+q(note->effect);
                        summary+=" [applicability unverified]";
                    }
                    const int raw=o.value("value_encoded").toInt(-1);
                    const int low=o.value("minimum_encoded").toInt(-1);
                    const int high=o.value("maximum_encoded").toInt(-1);
                    j1979_monitor_record extra{};
                    if(raw>=0&&raw<=65535&&low>=0&&low<=65535&&high>=0&&high<=65535&&
                       j1979_monitor_scale_additional_2011(static_cast<uint8_t>(scale),
                           static_cast<uint16_t>(raw),static_cast<uint16_t>(low),
                           static_cast<uint16_t>(high),&extra)){
                        summary+=" — "+QString::number(extra.value,'g',12)+" "+
                            QString::fromLatin1(extra.unit)+" (2011)";
                    }else if(raw>=0&&raw<=65535&&low>=0&&low<=65535&&high>=0&&high<=65535&&
                       j1979_monitor_scale_gm_reference(static_cast<uint8_t>(mid),static_cast<uint8_t>(tid),
                           static_cast<uint8_t>(scale),static_cast<uint16_t>(raw),
                           static_cast<uint16_t>(low),static_cast<uint16_t>(high),&extra)){
                        summary+=" — "+QString::number(extra.value,'g',12)+" "+
                            QString::fromLatin1(extra.unit)+" (GM rev4; applicability unverified)";
                    }
                }
            }
            item->setText(1,summary);
            for(auto it=o.begin();it!=o.end()&&nodes_<5000;++it)add(item,it.key(),it.value(),depth+1);
        }else if(value.isArray()){
            const auto a=value.toArray();item->setText(1,QString("%1 éléments").arg(a.size()));
            for(qsizetype i=0;i<a.size()&&nodes_<5000;++i)add(item,QString::number(i+1),a.at(i),depth+1);
        }else if(value.isNull())item->setText(1,"Non disponible");
        else if(value.isBool())item->setText(1,value.toBool()?"true":"false");
        else if(value.isString())item->setText(1,value.toString().left(4096));
        else {
            auto display=QString::number(value.toDouble(),'g',16);
            if(parent&&((mode08_&&parent->text(0)=="supported_tests")||
                       parent->text(0)=="advertised_control_tests")){
                const auto tid=value.toInt(-1);
                if(tid>=0&&tid<=255&&value.toDouble()==tid)
                    if(const auto key=cd::j1979::mode08::documentary_key(static_cast<unsigned>(tid))){
                        const bool fr=QLocale().language()==QLocale::French;
                        if(tid==1)display+=fr?" — Préparation du test EVAP":" — EVAP leak test preparation";
                        else if(tid==2)display+=fr?" — Régénération du FAP":" — Diesel particulate filter regeneration";
                        else if(tid==3)display+=fr?" — Réinitialisation après réparation antipollution":" — Inducement system re-initialization after repair";
                        else display+=" — "+q(*key);
                        if(parent->text(0)=="advertised_control_tests")
                            display+=fr?" (déclaré dans le rapport, exécution non vérifiée)":
                                " (reported availability, execution unverified)";
                    }
            }
            if(mode06_&&name=="monitor_id"){
                const auto mid=value.toInt(-1);
                if(mid>=0&&mid<=255&&value.toDouble()==mid){
                    if(const auto key=cd::j1979::monitor_key(static_cast<unsigned>(mid)))
                        display+=" — "+q(*key);
                    if(const auto key=cd::j1979::monitor_key_2011(static_cast<unsigned>(mid)))
                        display+=" — "+q(*key)+" (2011)";
                }
            }
            item->setText(1,display);
        }
    }
public:
    explicit ReportView(QWidget* parent=nullptr):QWidget(parent){
        auto* layout=new QVBoxLayout(this);
        scope_=new QLabel("Aucun fichier chargé. Un rapport affiché n’est pas une validation physique.");
        scope_->setWordWrap(true);layout->addWidget(scope_);
        auto* tabs=new QTabWidget;
        tree_=new QTreeWidget;tree_->setHeaderLabels({"Champ","Valeur"});
        tree_->header()->setSectionResizeMode(0,QHeaderView::ResizeToContents);
        tree_->header()->setStretchLastSection(true);tree_->setUniformRowHeights(true);
        raw_=new QPlainTextEdit;raw_->setReadOnly(true);raw_->setLineWrapMode(QPlainTextEdit::NoWrap);
        tabs->addTab(tree_,"Données structurées");tabs->addTab(raw_,"Aperçu du fichier");layout->addWidget(tabs);
    }
    void load(const QString& name){
        tree_->clear();raw_->clear();nodes_=0;mode06_=false;mode08_=false;
        QFileInfo info(name);
        if(!info.isFile()||info.isSymLink()){
            scope_->setText("Fichier régulier local non disponible.");return;
        }
        QFile f(name);
        if(!f.open(QIODevice::ReadOnly)){scope_->setText(f.errorString());return;}
        const auto bytes=f.read(preview_limit+1);
        if(bytes.size()>preview_limit){
            raw_->setPlainText(QString::fromUtf8(bytes.first(preview_limit)));
            scope_->setText("Fichier volumineux : aperçu limité à 4 Mio. Le rapport complet reste sur disque.");
            return;
        }
        raw_->setPlainText(QString::fromUtf8(bytes));
        QJsonParseError parse{};
        const auto doc=QJsonDocument::fromJson(bytes,&parse);
        if(parse.error!=QJsonParseError::NoError){
            scope_->setText("Aperçu texte/CSV ou JSON non analysable. Aucun statut de validation déduit.");
            return;
        }
        if(doc.isObject()){
            const auto o=doc.object();
            const auto schema=o.value("schema").toString();
            mode06_=schema.startsWith("camarodiag-j1979-mode06-");
            mode08_=schema.startsWith("camarodiag-j1979-mode08-");
            scope_->setText("Schéma : "+schema+" — aperçu local non authentifié, sans preuve de véhicule réel.");
            // Put key outcome fields at the top without interpreting their meaning.
            for(const auto& key:{"completed","verified","consistent","stop_reason","declared_vin","observed_vin",
                                  "vin","identity_rechecked","physical_vehicle_verified","source_sha256","mode08_tid_events",
                                  "advertised_control_tests"})
                if(o.contains(key))add(nullptr,key,o.value(key),0);
            add(nullptr,"Rapport complet",QJsonValue(o),0);
        }else add(nullptr,"Rapport",QJsonValue(doc.array()),0);
        if(nodes_>=5000)scope_->setText(scope_->text()+" Arbre limité à 5 000 éléments.");
        tree_->expandToDepth(0);
    }
};
class DebugAbout final:public QWidget{
    QProcess* process_{};
    QPushButton *check_{},*download_{};
    QLabel* status_{};
    QString executable_,run_,artifact_;
    QByteArray output_;
    bool opening_{};
    QString tr2(const char* fr,const char* en)const{return QString::fromUtf8(QLocale().language()==QLocale::French?fr:en);}
    void invalidate(){run_.clear();artifact_.clear();download_->setVisible(false);download_->setEnabled(false);}
    void complete(int code,QProcess::ExitStatus exit){
        check_->setEnabled(true);
        if(code!=0||exit!=QProcess::NormalExit||output_.size()>65536){
            invalidate();status_->setText(tr2("Connexion propriétaire refusée ou artefact indisponible.","Owner sign-in rejected or artifact unavailable."));return;
        }
        const auto doc=QJsonDocument::fromJson(output_);
        const auto obj=doc.object();const auto state=obj.value("status").toString();
        if(opening_&&state=="opened"){
            invalidate();status_->setText(tr2("Téléchargement ouvert dans GitHub. Actualisez pour recommencer.","GitHub download opened. Refresh to start again."));return;
        }
        if(!opening_&&state=="available"){
            const auto run=obj.value("run").toInteger(),id=obj.value("id").toInteger();
            const auto commit=obj.value("commit").toString();
            if(run>0&&id>0&&commit.size()==40){
                run_=QString::number(run);artifact_=QString::number(id);
                status_->setText(tr2("Version Debug disponible · commit ","Debug build available · commit ")+commit.left(12));
                download_->setVisible(true);download_->setEnabled(true);return;
            }
        }
        invalidate();status_->setText(tr2("Aucun artefact Debug compatible disponible.","No compatible Debug artifact available."));
    }
    void start(bool opening){
        if(process_->state()!=QProcess::NotRunning)return;
        const QString run=run_,id=artifact_;
        invalidate();opening_=opening;output_.clear();check_->setEnabled(false);
        status_->setText(tr2("Vérification du compte Google propriétaire dans le navigateur…","Verifying the Google owner account in your browser…"));
        QStringList args;
        if(opening)args={"--open-debug-update","desktop",run,id};
        else args={"--check-debug-updates","desktop"};
        process_->start(executable_,args);
    }
public:
    ~DebugAbout()override{stop_child(process_,this);}
    explicit DebugAbout(QString executable,QWidget* parent=nullptr):QWidget(parent),executable_(std::move(executable)){
        auto* layout=new QVBoxLayout(this);
        check_=new QPushButton(tr2("Connexion propriétaire","Owner sign-in"));
        download_=new QPushButton(tr2("Télécharger le Debug sur GitHub","Download Debug from GitHub"));
        status_=new QLabel;status_->setWordWrap(true);
        layout->addWidget(check_);layout->addWidget(download_);layout->addWidget(status_);
        process_=new QProcess(this);invalidate();
        connect(process_,&QProcess::readyReadStandardOutput,this,[this]{
            const auto data=process_->readAllStandardOutput();
            if(data.size()>65536-output_.size()){output_.resize(65537);process_->kill();return;}output_.append(data);
        });
        connect(process_,&QProcess::readyReadStandardError,this,[this]{process_->readAllStandardError();});
        connect(process_,qOverload<int,QProcess::ExitStatus>(&QProcess::finished),this,[this](int code,QProcess::ExitStatus exit){complete(code,exit);});
        connect(process_,&QProcess::errorOccurred,this,[this](QProcess::ProcessError e){if(e==QProcess::FailedToStart)complete(2,QProcess::CrashExit);});
        connect(check_,&QPushButton::clicked,this,[this]{start(false);});
        connect(download_,&QPushButton::clicked,this,[this]{if(!run_.isEmpty()&&!artifact_.isEmpty())start(true);});
    }
};
class FirmwareRomAbout final:public QWidget{
    QComboBox* ports_{};
    QCheckBox* isolated_{};
    QPushButton *refresh_{},*probe_{},*first_{},*update_{},*cancel_{};
    QLabel* status_{};
    QProcess* process_{};
    QString executable_;
    QByteArray output_,input_;
    enum class Operation{probe,first,update};
    Operation operation_{Operation::probe};
    bool diagnostic_busy_{},maintenance_busy_{};
    std::function<void(bool)> on_busy_;
    QString tr2(const char* fr,const char* en)const{return QString::fromUtf8(QLocale().language()==QLocale::French?fr:en);}
    void controls(){
        const bool idle=!diagnostic_busy_&&!maintenance_busy_&&process_->state()==QProcess::NotRunning;
        ports_->setEnabled(idle);isolated_->setEnabled(idle);refresh_->setEnabled(idle);
        const bool ready=idle&&isolated_->isChecked()&&ports_->currentIndex()>=0;
        probe_->setEnabled(ready);first_->setEnabled(ready);update_->setEnabled(ready);
        cancel_->setEnabled(maintenance_busy_);
    }
    void refresh(){
        ports_->clear();isolated_->setChecked(false);status_->clear();
        std::error_code ec;
        for(const auto& entry:std::filesystem::directory_iterator("/dev",ec))
            if(cd::firmware_usb::native_esp_usb(entry.path()))
                ports_->addItem(QString::fromStdString(entry.path().string()));
        ports_->setCurrentIndex(-1);controls();
    }
    void start(Operation operation,QStringList args,QByteArray input={}){
        if(diagnostic_busy_||maintenance_busy_||process_->state()!=QProcess::NotRunning||!isolated_->isChecked()||ports_->currentIndex()<0)return;
        maintenance_busy_=true;
        if(on_busy_)on_busy_(true);
        operation_=operation;output_.clear();input_=std::move(input);
        status_->setText(operation==Operation::update?tr2("Mise à jour USB-C…","USB-C update…"):
            tr2("Connexion propriétaire dans le navigateur…","Owner sign-in in browser…"));
        process_->start(executable_,args);controls();
    }
    void consume(){
        const auto data=process_->readAllStandardOutput();
        if(operation_==Operation::probe){
            if(data.size()>65536-output_.size()){output_.resize(65537);process_->kill();return;}
            output_.append(data);return;
        }
        output_.append(data);
        if(output_.size()>4096)output_=output_.right(4096);
        auto last=output_.lastIndexOf('\r');
        if(last>=0){
            const auto value=QString::fromUtf8(output_.mid(last+1)).trimmed();
            if(!value.isEmpty())status_->setText(value);
        }
    }
    void finish(int code,QProcess::ExitStatus exit){
        consume();
        const bool ok=code==0&&exit==QProcess::NormalExit;
        if(operation_==Operation::probe){
            const auto obj=QJsonDocument::fromJson(output_).object();
            if(ok&&obj.value("status").toString()=="rom_detected"&&obj.value("chip_id").toInt()==9){
                status_->setText(tr2("ROM du CamaroDiag Connecteur détectée · ECO ","CamaroDiag Connector ROM detected · ECO ")+
                    QString::number(obj.value("eco_version").toInteger()));
            }else status_->setText(tr2("Inspection ROM refusée.","ROM inspection failed."));
        }else if(ok){
            status_->setText(tr2("Mémoire flash vérifiée. Redémarrez et vérifiez le connecteur.",
                "Flash verified. Restart and check connector operation."));
        }else status_->setText(tr2("Flash interrompu ou refusé. Vérifiez avant de redémarrer.",
            "Flash interrupted or refused. Check before restarting."));
        input_.clear();isolated_->setChecked(false);maintenance_busy_=false;controls();
        if(on_busy_)on_busy_(false);
    }
public:
    ~FirmwareRomAbout()override{on_busy_={};stop_child(process_,this);}
    void set_diagnostic_busy(bool busy){diagnostic_busy_=busy;controls();}
    void on_busy(std::function<void(bool)> callback){on_busy_=std::move(callback);}
    // Offscreen UI fixture: exercise the real enable/disable rules without
    // accessing USB or launching a child process.
    bool self_test_gate(){
        ports_->addItem(QStringLiteral("/dev/ttyACM-test"));
        ports_->setCurrentIndex(ports_->count()-1);isolated_->setChecked(true);
        const bool ready=probe_->isEnabled()&&first_->isEnabled()&&update_->isEnabled()&&!cancel_->isEnabled();
        set_diagnostic_busy(true);
        const bool blocked=!probe_->isEnabled()&&!first_->isEnabled()&&!update_->isEnabled()&&!cancel_->isEnabled();
        set_diagnostic_busy(false);
        const bool restored=probe_->isEnabled()&&first_->isEnabled()&&update_->isEnabled();
        refresh();return ready&&blocked&&restored;
    }
    explicit FirmwareRomAbout(QString executable,QWidget* parent=nullptr):QWidget(parent),executable_(std::move(executable)){
        auto* layout=new QVBoxLayout(this);
        layout->addWidget(new QLabel(tr2("Firmware du CamaroDiag Connecteur — USB-C","CamaroDiag Connector firmware — USB-C")));
        auto* info=new QLabel(tr2("La mise à jour télécharge le binaire officiel, contrôle le SHA-256 et vérifie la mémoire flash. Premier flash : compte propriétaire et mode ROM.",
            "Update downloads the official binary, checks SHA-256 and verifies flash. First flash: owner account and ROM mode."));
        info->setWordWrap(true);layout->addWidget(info);
        ports_=new QComboBox;
        isolated_=new QCheckBox(tr2("Connecteur débranché du véhicule","Connector disconnected from vehicle"));
        refresh_=new QPushButton(tr2("Actualiser les ports USB natifs","Refresh native USB ports"));
        probe_=new QPushButton(tr2("Inspecter la ROM","Inspect ROM"));
        first_=new QPushButton(tr2("Premier flash (propriétaire)","First flash (owner)"));
        update_=new QPushButton(tr2("Mettre à jour le firmware","Update firmware"));
        update_->setObjectName("camaroPrimaryAction");
        cancel_=new QPushButton(tr2("Annuler","Cancel"));
        status_=new QLabel;status_->setWordWrap(true);
        layout->addWidget(refresh_);layout->addWidget(ports_);layout->addWidget(isolated_);
        layout->addWidget(probe_);layout->addWidget(first_);layout->addWidget(update_);layout->addWidget(cancel_);layout->addWidget(status_);
        process_=new QProcess(this);
        connect(ports_,qOverload<int>(&QComboBox::currentIndexChanged),this,[this](int){isolated_->setChecked(false);controls();});
        connect(isolated_,&QCheckBox::toggled,this,[this](bool){controls();});
        connect(refresh_,&QPushButton::clicked,this,[this]{refresh();});
        connect(probe_,&QPushButton::clicked,this,[this]{
            start(Operation::probe,{"--probe-connector-rom",ports_->currentText(),"--isolated"});
        });
        connect(first_,&QPushButton::clicked,this,[this]{
            const auto directory=QFileDialog::getExistingDirectory(this,tr2("Dossier du premier flash","First-install directory"));
            if(directory.isEmpty())return;
            if(QMessageBox::question(this,tr2("Premier flash","First flash"),tr2("Installer sur une carte vierge isolée ?","Install on an isolated blank board?"))!=QMessageBox::Yes)return;
            start(Operation::first,{"--first-install-connector-firmware",ports_->currentText(),directory,"--isolated"},"INSTALL\n");
        });
        connect(update_,&QPushButton::clicked,this,[this]{
            start(Operation::update,{"--update-connector-firmware",ports_->currentText(),"--official","--isolated"},"UPDATE\n");
        });
        connect(cancel_,&QPushButton::clicked,this,[this]{if(process_->state()!=QProcess::NotRunning)process_->kill();});
        connect(process_,&QProcess::started,this,[this]{
            if(!input_.isEmpty())process_->write(input_);
            process_->closeWriteChannel();controls();
        });
        connect(process_,&QProcess::readyReadStandardOutput,this,[this]{consume();});
        connect(process_,&QProcess::readyReadStandardError,this,[this]{process_->readAllStandardError();});
        connect(process_,qOverload<int,QProcess::ExitStatus>(&QProcess::finished),this,[this](int code,QProcess::ExitStatus exit){finish(code,exit);});
        connect(process_,&QProcess::errorOccurred,this,[this](QProcess::ProcessError e){if(e==QProcess::FailedToStart)finish(2,QProcess::CrashExit);});
        refresh();
    }
};
class ReleaseAbout final:public QWidget{
    FirmwareRomAbout* firmware_{};
    QProcess* query_{};
    QProcess* command_{};
    QLabel* status_{};
    QLabel* version_{};
    QPushButton* check_{};
    QPushButton* download_{};
    QString executable_,installed_,candidate_,filename_;
    QByteArray output_;
    bool downloading_{};
    QString tr2(const char* fr,const char* en)const{return QString::fromUtf8(QLocale().language()==QLocale::French?fr:en);}
    void reset_candidate(){candidate_.clear();filename_.clear();download_->setEnabled(false);}
    void finish_command(int code,QProcess::ExitStatus exit){
        check_->setEnabled(!installed_.isEmpty());reset_candidate();
        if(exit!=QProcess::NormalExit||code!=0||output_.size()>65536){
            status_->setText(tr2("Échec de la vérification ou du téléchargement.","Update check or download failed."));return;
        }
        const auto doc=QJsonDocument::fromJson(output_);
        const auto obj=doc.object();const auto state=obj.value("status").toString();
        if(downloading_&&state=="download_verified"){
            status_->setText(tr2("Paquet vérifié et enregistré. Installation manuelle avec les droits système.","Verified package saved. Install manually with system permissions."));return;
        }
        if(!downloading_&&state=="no_compatible_release"){
            status_->setText(tr2("Aucune version Release compatible plus récente.","No newer compatible Release package."));return;
        }
        if(!downloading_&&state=="available"){
            candidate_=obj.value("version").toString();filename_=obj.value("name").toString();
            if(!candidate_.isEmpty()&&!filename_.isEmpty()&&!filename_.contains('/')&&!filename_.contains('\\')){
                status_->setText(tr2("Version disponible : ","Available version: ")+candidate_+" · "+obj.value("architecture").toString());
                download_->setEnabled(true);return;
            }
        }
        reset_candidate();status_->setText(tr2("Réponse invalide.","Invalid response."));
    }
    void start(QStringList args,bool download){
        if(command_->state()!=QProcess::NotRunning)return;
        output_.clear();downloading_=download;check_->setEnabled(false);download_->setEnabled(false);
        status_->setText(download?tr2("Téléchargement et vérification…","Downloading and verifying…"):tr2("Recherche…","Checking…"));
        command_->start(executable_,args);
    }
public:
    ~ReleaseAbout()override{firmware_->on_busy({});stop_child(query_,this);stop_child(command_,this);}
    void set_diagnostic_busy(bool busy){firmware_->set_diagnostic_busy(busy);}
    void on_firmware_busy(std::function<void(bool)> callback){firmware_->on_busy(std::move(callback));}
    bool self_test_firmware_gate(){return firmware_->self_test_gate();}
    explicit ReleaseAbout(QString executable,QWidget* parent=nullptr):QWidget(parent),executable_(std::move(executable)){
        auto* layout=new QVBoxLayout(this);
        version_=new QLabel(tr2("Version installée : détection…","Installed version: detecting…"));
        status_=new QLabel;status_->setWordWrap(true);
        check_=new QPushButton(tr2("Rechercher une version Release","Check Release updates"));
        download_=new QPushButton(tr2("Enregistrer le paquet vérifié","Save verified package"));
        check_->setEnabled(false);download_->setEnabled(false);
        layout->addWidget(version_);layout->addWidget(check_);layout->addWidget(download_);layout->addWidget(status_);
        layout->addWidget(new DebugAbout(executable_));
        firmware_=new FirmwareRomAbout(executable_);
        layout->addWidget(firmware_);
        layout->addStretch();
        command_=new QProcess(this);query_=new QProcess(this);
        connect(command_,&QProcess::readyReadStandardOutput,this,[this]{
            const auto data=command_->readAllStandardOutput();
            if(data.size()>65536-output_.size()){output_.resize(65537);command_->kill();return;}
            output_.append(data);
        });
        connect(command_,&QProcess::readyReadStandardError,this,[this]{command_->readAllStandardError();});
        connect(command_,qOverload<int,QProcess::ExitStatus>(&QProcess::finished),this,[this](int code,QProcess::ExitStatus exit){finish_command(code,exit);});
        connect(command_,&QProcess::errorOccurred,this,[this](QProcess::ProcessError e){if(e==QProcess::FailedToStart)finish_command(2,QProcess::CrashExit);});
        connect(query_,qOverload<int,QProcess::ExitStatus>(&QProcess::finished),this,[this](int code,QProcess::ExitStatus exit){
            if(code==0&&exit==QProcess::NormalExit)installed_=QString::fromUtf8(query_->readAllStandardOutput()).trimmed();
            version_->setText(tr2("Version installée : ","Installed version: ")+(installed_.isEmpty()?tr2("non détectée","not detected"):installed_));
            check_->setEnabled(!installed_.isEmpty());
        });
        connect(query_,&QProcess::errorOccurred,this,[this](QProcess::ProcessError e){if(e==QProcess::FailedToStart)version_->setText(tr2("Version installée non détectée.","Installed version not detected."));});
        connect(check_,&QPushButton::clicked,this,[this]{reset_candidate();start({"--check-updates","release",installed_,"desktop"},false);});
        connect(download_,&QPushButton::clicked,this,[this]{
            if(candidate_.isEmpty()||filename_.isEmpty())return;
            const auto path=QFileDialog::getSaveFileName(this,tr2("Nouveau paquet Debian","New Debian package"),filename_,"Debian (*.deb)");
            if(path.isEmpty())return;
            start({"--download-update","release",installed_,"desktop",candidate_,path},true);
        });
        query_->start("/usr/bin/dpkg-query",{"-W","-f=${Version}","camarodiag-native-j1979-desktop"});
    }
};
class Window final:public QMainWindow{
    QComboBox* operation_{};
    QFormLayout* fields_{};
    QWidget* form_{};
    QLabel* description_{};
    QLabel* status_{};
    QPlainTextEdit* preview_{};
    QPlainTextEdit* console_{};
    QPushButton *start_{},*confirm_{},*cancel_{},*open_{};
    QTimer* timer_{};
    QTabWidget* tabs_{};
    ReportView* report_{};
    ReleaseAbout* about_{};
    bool firmware_busy_{};
    std::map<std::string,QWidget*,std::less<>> widgets_;
    cd::desktop::Process process_;
    QString output_;
    QString executable_;
    bool physical_{},closing_{},cancel_requested_{};
    QString blocked_auto_interface_,launched_auto_interface_;
    cd::desktop::Consent consent_{cd::desktop::Consent::none};
    const Operation& selected()const{return cd::desktop::operations().at(static_cast<std::size_t>(operation_->currentIndex()));}
    Values values()const{
        Values out;
        for(const auto& [key,widget]:widgets_){
            if(auto* check=qobject_cast<QCheckBox*>(widget))out.emplace(key,check->isChecked()?"true":"false");
            else if(auto* edit=qobject_cast<QLineEdit*>(widget))out.emplace(key,u(edit->text().trimmed()));
            else if(auto* combo=qobject_cast<QComboBox*>(widget))out.emplace(key,u(combo->currentData().toString()));
        }
        return out;
    }
    QString tr2(const char* fr,const char* en)const{
        return QString::fromUtf8(QLocale().language()==QLocale::French?fr:en);
    }
    QComboBox* auto_selector()const{
        const auto i=widgets_.find("baud");
        return i==widgets_.end()?nullptr:qobject_cast<QComboBox*>(i->second);
    }
    QString selected_interface()const{
        const auto i=widgets_.find("interface");
        if(i==widgets_.end())return {};
        const auto* edit=qobject_cast<QLineEdit*>(i->second);
        return edit?edit->text().trimmed():QString{};
    }
    QString automatic_label()const{
        return tr2("Automatique (débit configuré par Linux)","Automatic (Linux configured bitrate)");
    }
    void refresh_auto_selector(){
        auto* combo=auto_selector();
        if(!combo)return;
        const auto name=selected_interface();
        // Editing unrelated fields must not release the failure lock.
        // A nonempty different interface represents a fresh link context.
        if(!name.isEmpty()&&!blocked_auto_interface_.isEmpty()&&name!=blocked_auto_interface_)
            blocked_auto_interface_.clear();
        const QSignalBlocker guard(combo);
        const auto index=combo->findData(QStringLiteral("auto"));
        if(!blocked_auto_interface_.isEmpty()&&(name.isEmpty()||name==blocked_auto_interface_)){
            if(index>=0){
                const bool was_auto=combo->currentIndex()==index;
                combo->removeItem(index);
                if(was_auto)combo->setCurrentIndex(-1);
            }
        }else if(index<0){
            combo->insertItem(0,automatic_label(),QStringLiteral("auto"));
            combo->setCurrentIndex(0);
        }
    }
    void show_preview(){
        if(process_.running())return;
        refresh_auto_selector();
        try{
            if(auto* combo=auto_selector();combo&&combo->currentIndex()<0)
                throw std::invalid_argument(u(tr2("Auto indisponible : choisissez explicitement 250 ou 500 kbit/s.",
                    "Auto unavailable: explicitly choose 250 or 500 kbit/s.")));
            auto inv=cd::desktop::prepare(selected(),values());
            preview_->setPlainText(q(cd::desktop::preview(inv)));start_->setEnabled(!firmware_busy_);
            status_->setText(firmware_busy_?"Maintenance du connecteur en cours.":inv.physical?"Paramètres valides. Autorisation interactive requise.":"Paramètres valides. Analyse hors ligne.");
        }catch(const std::exception& e){
            preview_->clear();start_->setEnabled(false);status_->setText(q(e.what()));
        }
    }
    void rebuild(){
        widgets_.clear();
        while(fields_->rowCount())fields_->removeRow(0);
        const auto& op=selected();description_->setText(q(op.description));
        for(const auto& f:op.fields){
            if(f.kind==FieldKind::check){
                auto* check=new QCheckBox(q(f.label));
                widgets_.emplace(f.key,check);fields_->addRow("",check);
                connect(check,&QCheckBox::toggled,this,[this]{show_preview();});continue;
            }
            // Only the SocketCAN operations whose CLI accepts auto expose this selector.
            // Never apply CAN bus rates to the separate serial-adapter baud field.
            if(f.key=="baud"&&f.kind==FieldKind::text&&f.placeholder=="auto"){
                auto* combo=new QComboBox;
                combo->addItem(automatic_label(),QStringLiteral("auto"));
                combo->addItem("250 kbit/s",QStringLiteral("250000"));
                combo->addItem("500 kbit/s",QStringLiteral("500000"));
                combo->setToolTip(tr2("Lecture du débit configuré par le noyau ; aucune reconfiguration du bus. En cas d’échec, choisissez un débit compatible.",
                    "Reads the kernel-configured bitrate without reconfiguring the bus. If unavailable, choose a compatible bitrate."));
                widgets_.emplace(f.key,combo);fields_->addRow(q(f.label),combo);
                connect(combo,qOverload<int>(&QComboBox::currentIndexChanged),this,[this](int){show_preview();});
                continue;
            }
            auto* edit=new QLineEdit;edit->setMaxLength(4096);edit->setPlaceholderText(q(f.placeholder));
            widgets_.emplace(f.key,edit);
            if(f.kind==FieldKind::decimal&&!f.required&&!f.placeholder.empty())edit->setText(q(f.placeholder));
            auto label=q(f.label)+(f.required?" *":"");
            if(f.kind==FieldKind::input_file||f.kind==FieldKind::output_file||
               f.kind==FieldKind::new_directory||f.kind==FieldKind::existing_directory){
                auto* row=new QWidget;auto* horizontal=new QHBoxLayout(row);
                horizontal->setContentsMargins(0,0,0,0);horizontal->addWidget(edit,1);
                auto* browse=new QPushButton("Parcourir…");horizontal->addWidget(browse);
                connect(browse,&QPushButton::clicked,this,[this,edit,f]{
                    QString path;
                    if(f.kind==FieldKind::input_file)
                        path=QFileDialog::getOpenFileName(this,q(f.label),edit->text());
                    else if(f.kind==FieldKind::existing_directory)
                        path=QFileDialog::getExistingDirectory(this,q(f.label),edit->text());
                    else if(f.kind==FieldKind::output_file)
                        path=QFileDialog::getSaveFileName(this,q(f.label),edit->text(),{},nullptr,QFileDialog::DontConfirmOverwrite);
                    else{
                        const auto parent=QFileDialog::getExistingDirectory(this,"Choisir le répertoire parent");
                        if(!parent.isEmpty())path=QDir(parent).filePath("camarodiag-journals");
                    }
                    if(!path.isEmpty())edit->setText(path);
                });
                fields_->addRow(label,row);
            }else fields_->addRow(label,edit);
            connect(edit,&QLineEdit::textChanged,this,[this]{show_preview();});
        }
        show_preview();
    }
    void append_console(const QString& data){
        if(data.isEmpty())return;
        auto cursor=console_->textCursor();cursor.movePosition(QTextCursor::End);cursor.insertText(data);
        if(console_->document()->characterCount()>250000){
            cursor.movePosition(QTextCursor::Start);
            cursor.movePosition(QTextCursor::Right,QTextCursor::KeepAnchor,console_->document()->characterCount()-200000);
            cursor.removeSelectedText();cursor.insertText("[Début du journal affiché tronqué]\n");
        }
        cursor.movePosition(QTextCursor::End);console_->setTextCursor(cursor);console_->ensureCursorVisible();
    }
    void set_running(bool running){
        operation_->setEnabled(!running);form_->setEnabled(!running);
        start_->setEnabled(!running&&!firmware_busy_);cancel_->setEnabled(running);confirm_->setEnabled(false);
        if(about_)about_->set_diagnostic_busy(running);
    }
    void launch(){
        if(firmware_busy_||process_.running())return;
        try{
            if(auto* combo=auto_selector();combo&&combo->currentIndex()<0)return;
            const auto operation_id=selected().id;
            const auto current=values();const auto inv=cd::desktop::prepare(selected(),current);
            output_=q(current.at("output"));physical_=inv.physical;
            consent_=cd::desktop::consent_for(selected());
            if(cd::desktop::mutating(consent_)){
                const auto warning=QMessageBox::warning(this,"Avertissement maintenance",
                    "L’effacement des DTC peut supprimer des données de diagnostic et les états de préparation. "
                    "Le test EVAP est actif. Vérifiez les conditions constructeur. "
                    "Une opération interrompue doit être examinée ; aucun réessai automatique."+
                    QString(consent_==cd::desktop::Consent::vehicle_wide?
                        "\n\nLa requête fonctionnelle peut affecter des calculateurs non observés.":""),
                    QMessageBox::Ok|QMessageBox::Cancel,QMessageBox::Cancel);
                if(warning!=QMessageBox::Ok)return;
            }
            if(physical_){
                const auto consent=QMessageBox::question(this,"Périmètre véhicule",
                    "Véhicule immobilisé, véhicule et calculateur autorisés, interface sélectionnée et périmètre vérifiés ?\n\n"
                    "Le moteur demandera encore votre confirmation avant de communiquer.",
                    QMessageBox::Yes|QMessageBox::No,QMessageBox::No);
                if(consent!=QMessageBox::Yes)return;
            }
            confirm_->setText(cd::desktop::mutating(consent_)?"Confirmer la maintenance":
                consent_==cd::desktop::Consent::archive?"Confirmer la récupération":"Confirmer la lecture");
            console_->clear();append_console(q(cd::desktop::preview(inv))+"\n");
            // Modal consent dialogs can run a nested event loop. Recheck the
            // shared local operation gate just before starting a child.
            if(firmware_busy_||process_.running()||selected().id!=operation_id||values()!=current)return;
            launched_auto_interface_.clear();
            if(auto* combo=auto_selector();combo&&combo->currentData().toString()=="auto")
                launched_auto_interface_=selected_interface();
            cancel_requested_=false;
            process_.start(u(executable_),inv);
            set_running(true);tabs_->setCurrentIndex(0);timer_->start(40);
            status_->setText(physical_?"En attente du moteur et de son consentement.":"Analyse hors ligne en cours.");
        }catch(const std::exception& e){QMessageBox::warning(this,"Exécution refusée",q(e.what()));show_preview();}
    }
    void tick(){
        try{
            append_console(q(process_.drain()));
            confirm_->setEnabled(process_.awaiting_consent());
            if(process_.awaiting_consent())status_->setText("Le moteur demande le consentement. Vérifiez le message puis confirmez explicitement.");
            int code{};
            if(!process_.poll(code))return;
            append_console(q(process_.drain()));
            timer_->stop();set_running(false);
            status_->setText(code==0?"Commande terminée avec code 0 — examiner le rapport.":
                QString("Commande interrompue ou incomplète (code %1). Aucun réessai automatique.").arg(code));
            if(code==cd::j1979::socketcan::automatic_bitrate_unavailable_exit&&
                !cancel_requested_&&!launched_auto_interface_.isEmpty()&&
                selected_interface()==launched_auto_interface_){
                blocked_auto_interface_=launched_auto_interface_;
                show_preview();
                status_->setText(tr2("Autodétection indisponible. Sélectionnez un débit manuel compatible ; aucune requête envoyée.",
                    "Auto-detection unavailable. Select a compatible manual bitrate; no request sent."));
            }else if(auto* combo=auto_selector();combo&&combo->currentIndex()<0){
                start_->setEnabled(false);
            }
            launched_auto_interface_.clear();
            append_console(QString("\n[Code de sortie : %1]\n").arg(code));
            if(QFileInfo(output_).isFile()){report_->load(output_);tabs_->setCurrentIndex(1);}
            if(closing_)close();
        }catch(const std::exception& e){
            process_.cancel();status_->setText(q(e.what()));confirm_->setEnabled(false);
        }
    }
protected:
    void closeEvent(QCloseEvent* event)override{
        if(firmware_busy_){
            QMessageBox::information(this,"Maintenance USB-C","Terminez ou annulez le flash dans À propos avant de fermer.");
            event->ignore();return;
        }
        if(!process_.running()){event->accept();return;}
        if(QMessageBox::question(this,"Campagne active","Demander l’arrêt local puis fermer après la sortie du moteur ?",
            QMessageBox::Yes|QMessageBox::No,QMessageBox::No)==QMessageBox::Yes){
            closing_=true;cancel_requested_=true;process_.cancel();confirm_->setEnabled(false);cancel_->setEnabled(false);
        }
        event->ignore();
    }
public:
    ~Window()override{if(about_)about_->on_firmware_busy({});}
    bool self_test_ui(){
        if(!about_||!about_->self_test_firmware_gate())return false;
        auto* flex=findChild<QWidget*>("flexFuelCrossOsPanel");
        if(!flex)return false;
        auto* flexCompare=flex->findChild<QPushButton*>("flexFuelCrossOsCompare");
        auto* flexCancel=flex->findChild<QPushButton*>("flexFuelCrossOsCancel");
        if(!flexCompare||!flexCancel||flexCompare->isEnabled()||flexCancel->isEnabled())return false;
        auto* vat=findChild<QWidget*>("vatNumericPanel");
        if(!vat)return false;
        auto* vatInspect=vat->findChild<QPushButton*>("vatNumericInspect");
        auto* vatCancel=vat->findChild<QPushButton*>("vatNumericCancel");
        if(!vatInspect||!vatCancel||vatInspect->isEnabled()||vatCancel->isEnabled())return false;
        auto* history=findChild<QWidget*>("gdsHistoryPanel");
        if(!history)return false;
        auto* input=history->findChild<QPlainTextEdit*>("gdsHistoryInput");
        auto* secondInput=history->findChild<QPlainTextEdit*>("gdsHistorySecondInput");
        auto* layout=history->findChild<QComboBox*>("gdsHistoryLayout");
        auto* order=history->findChild<QComboBox*>("gdsHistoryOrder");
        auto* preview=history->findChild<QPushButton*>("gdsHistoryPreview");
        auto* output=history->findChild<QPlainTextEdit*>("gdsHistoryResult");
        if(!input||!secondInput||!layout||!order||!preview||!output||preview->isEnabled())return false;
        input->setPlainText(QStringLiteral("035501020304FEDCBA9807")+QString(160,QChar('0'))+QStringLiteral("09"));
        if(preview->isEnabled())return false;
        layout->setCurrentIndex(0);order->setCurrentIndex(0);
        if(!preview->isEnabled())return false;
        preview->click();
        const auto report=QJsonDocument::fromJson(output->toPlainText().toUtf8()).object();
        if(report.value("layout_verified").toBool(true)||report.value("slots").toArray().size()!=10||
            report.value("slots").toArray().first().toObject().value("cvn_hex").toString()!="FEDCBA98")return false;
        secondInput->setPlainText(input->toPlainText());
        if(!preview->isEnabled()||!output->toPlainText().isEmpty())return false;
        preview->click();
        const auto comparison=QJsonDocument::fromJson(output->toPlainText().toUtf8()).object();
        if(comparison.value("schema").toString()!="camarodiag-gds-calibration-history-comparison-v1"||
            !comparison.value("identical_raw_layout").toBool()||comparison.value("permits_programming").toBool(true))return false;
        secondInput->setPlainText(QString(1025,QChar('0')));
        if(preview->isEnabled())return false;
        secondInput->clear();
        order->setCurrentIndex(1);
        if(!output->toPlainText().isEmpty())return false;
        input->setPlainText(QString(1025,QChar('0')));
        if(preview->isEnabled())return false;
        input->clear();layout->setCurrentIndex(-1);order->setCurrentIndex(-1);
        auto* mode=history->findChild<QComboBox*>("gdsHistoryInputMode");
        if(!mode)return false;
        mode->setCurrentIndex(2);
        input->setPlainText(QStringLiteral("5A29")+QString(184,QChar('F')));
        if(!preview->isEnabled()||layout->isEnabled()||order->isEnabled()||secondInput->isEnabled())return false;
        preview->click();
        const auto envelope=QJsonDocument::fromJson(output->toPlainText().toUtf8()).object();
        if(envelope.value("kind").toString()!="HISTORY_BUFFER_CANDIDATE"||
            envelope.value("candidate_history_body_hex").toString()!=QString(184,QChar('F'))||
            envelope.value("permits_transmission").toBool(true)||envelope.value("paired").toBool(true))return false;
        mode->setCurrentIndex(1);
        if(!output->toPlainText().isEmpty())return false;
        input->setPlainText(QStringLiteral("AE01"));preview->click();
        if(QJsonDocument::fromJson(output->toPlainText().toUtf8()).object().value("kind").toString()!="CONTROL_AE_REQUEST")return false;
        mode->setCurrentIndex(2);preview->click();
        if(QJsonDocument::fromJson(output->toPlainText().toUtf8()).object().value("kind").toString()!="UNCLASSIFIED")return false;
        mode->setCurrentIndex(3);input->setPlainText(QStringLiteral("3BA101"));
        secondInput->clear();
        if(preview->isEnabled()||!secondInput->isEnabled())return false;
        secondInput->setPlainText(QStringLiteral("7BA1"));
        if(!preview->isEnabled())return false;
        preview->click();
        const auto shape=QJsonDocument::fromJson(output->toPlainText().toUtf8()).object();
        if(shape.value("status").toString()!="POSITIVE_SHAPE"||shape.value("paired").toBool(true)||
            shape.value("permits_transmission").toBool(true))return false;
        secondInput->setPlainText(QStringLiteral("7BA101"));preview->click();
        if(QJsonDocument::fromJson(output->toPlainText().toUtf8()).object().value("status").toString()!="MISMATCH")return false;
        mode->setCurrentIndex(2);secondInput->clear();
        input->setPlainText(QStringLiteral("X1"));preview->click();
        if(!output->toPlainText().isEmpty())return false;
        input->setPlainText(QString(16385,QChar('0')));
        if(preview->isEnabled())return false;
        mode->setCurrentIndex(0);input->clear();
        if(!layout->isEnabled()||!order->isEnabled()||preview->isEnabled())return false;
        const auto& ops=cd::desktop::operations();
        const auto found=std::find_if(ops.begin(),ops.end(),[](const auto& op){return op.id=="can-mode06-read";});
        if(found==ops.end())return false;
        operation_->setCurrentIndex(static_cast<int>(found-ops.begin()));
        auto* combo=auto_selector();
        auto* link=qobject_cast<QLineEdit*>(widgets_.at("interface"));
        if(!combo||!link||combo->currentData().toString()!="auto")return false;
        link->setText("can0");
        blocked_auto_interface_="can0";
        show_preview();
        if(combo->count()!=2||combo->findData(QStringLiteral("auto"))!=-1||
            combo->currentIndex()!=-1||start_->isEnabled())return false;
        combo->setCurrentIndex(0);
        if(combo->currentData().toString()!="250000")return false;
        qobject_cast<QLineEdit*>(widgets_.at("tx"))->setText("7E0");
        if(combo->findData(QStringLiteral("auto"))!=-1)return false;
        link->setText("can1");
        if(combo->count()!=3||combo->currentData().toString()!="auto")return false;
        return true;
    }
    Window(){
        setWindowTitle("CamaroDiag — SAE J1979 Linux");resize(1180,820);
        executable_=QDir(QCoreApplication::applicationDirPath()).filePath("camarodiag-native");
        auto* central=new QWidget;auto* main=new QVBoxLayout(central);
        auto* title=new QLabel("SAE J1979 · Diagnostic et preuves locales");
        QFont font=title->font();font.setPointSize(font.pointSize()+5);font.setBold(true);title->setFont(font);main->addWidget(title);
        auto* notice=new QLabel("Les opérations de maintenance sont séparées des lectures et nécessitent un avertissement puis une confirmation explicite. Aucun succès affiché ne constitue à lui seul une validation physique.");
        notice->setWordWrap(true);main->addWidget(notice);
        auto* splitter=new QSplitter(Qt::Horizontal);main->addWidget(splitter,1);
        auto* left=new QWidget;auto* options=new QVBoxLayout(left);
        operation_=new QComboBox;
        for(const auto& op:cd::desktop::operations())operation_->addItem(q(op.title));
        options->addWidget(operation_);
        description_=new QLabel;description_->setWordWrap(true);options->addWidget(description_);
        auto* scroll=new QScrollArea;scroll->setWidgetResizable(true);
        form_=new QWidget;fields_=new QFormLayout(form_);fields_->setFieldGrowthPolicy(QFormLayout::AllNonFixedFieldsGrow);
        scroll->setWidget(form_);options->addWidget(scroll,1);
        auto* box=new QGroupBox("Commande native (aperçu uniquement)");auto* command_layout=new QVBoxLayout(box);
        preview_=new QPlainTextEdit;preview_->setReadOnly(true);preview_->setMaximumHeight(130);
        command_layout->addWidget(preview_);options->addWidget(box);
        auto* buttons=new QHBoxLayout;
        start_=new QPushButton("Démarrer");confirm_=new QPushButton("Confirmer la lecture");
        cancel_=new QPushButton("Arrêter");buttons->addWidget(start_);buttons->addWidget(confirm_);buttons->addWidget(cancel_);
        options->addLayout(buttons);splitter->addWidget(left);
        auto* right=new QWidget;auto* evidence=new QVBoxLayout(right);
        tabs_=new QTabWidget;console_=new QPlainTextEdit;console_->setReadOnly(true);
        console_->setMaximumBlockCount(3000);report_=new ReportView;
        tabs_->addTab(console_,"Exécution locale");tabs_->addTab(report_,"Rapport");
        tabs_->addTab(gds_history_panel(),QLocale().language()==QLocale::French?"Historique ECU / GMLAN":"ECU history / GMLAN");
        tabs_->addTab(new FlexFuelCrossOsPanel(executable_),QLocale().language()==QLocale::French?"FlexFuel inter-OS":"Cross-OS FlexFuel");
        tabs_->addTab(new VatNumericPanel(executable_),QStringLiteral("VAT / FlexFuel"));
        about_=new ReleaseAbout(executable_);
        about_->on_firmware_busy([this](bool busy){firmware_busy_=busy;show_preview();});
        tabs_->addTab(about_,QLocale().language()==QLocale::French?"À propos":"About");
        evidence->addWidget(tabs_,1);
        open_=new QPushButton("Ouvrir un rapport existant…");evidence->addWidget(open_);
        splitter->addWidget(right);splitter->setSizes({510,650});
        status_=new QLabel;status_->setWordWrap(true);main->addWidget(status_);setCentralWidget(central);
        timer_=new QTimer(this);
        connect(timer_,&QTimer::timeout,this,[this]{tick();});
        connect(operation_,&QComboBox::currentIndexChanged,this,[this]{rebuild();});
        connect(start_,&QPushButton::clicked,this,[this]{launch();});
        connect(confirm_,&QPushButton::clicked,this,[this]{
            if(process_.approve())status_->setText("Consentement local transmis. Aucun réessai automatique.");
            else status_->setText("Consentement non transmis. Vérifiez le résultat de la commande.");
            confirm_->setEnabled(false);
        });
        connect(cancel_,&QPushButton::clicked,this,[this]{
            cancel_requested_=true;process_.cancel();confirm_->setEnabled(false);cancel_->setEnabled(false);status_->setText("Arrêt demandé au moteur ; attendre la fin de la commande.");
        });
        connect(open_,&QPushButton::clicked,this,[this]{
            const auto path=QFileDialog::getOpenFileName(this,"Ouvrir un rapport local",{}, "Rapports (*.json *.csv);;Tous les fichiers (*)");
            if(!path.isEmpty()){report_->load(path);tabs_->setCurrentIndex(1);}
        });
        set_running(false);rebuild();
    }
};
}
int main(int argc,char** argv){
    if(argc==2&&(QString::fromLocal8Bit(argv[1])=="--version"||QString::fromLocal8Bit(argv[1])=="-V")){
        printf("CamaroDiag %s\n",CAMARODIAG_VERSION);
        return 0;
    }
    QApplication app(argc,argv);
    app.setApplicationName("CamaroDiag J1979");app.setOrganizationName("CamaroDiag");
    app.setApplicationVersion(QStringLiteral(CAMARODIAG_VERSION));
    app.setStyle("Fusion");
    app.setStyleSheet(QStringLiteral(R"CAMARO(
        QWidget { background-color: #0B0E14; color: #F1F5F9; }
        QGroupBox { background-color: #35353D; border: 1px solid #334155; border-radius: 8px; margin-top: 12px; padding: 12px; }
        QLabel, QCheckBox, QRadioButton { background-color: transparent; }
        QGroupBox::title { subcontrol-origin: margin; left: 12px; color: #F59E0B; }
        QLineEdit, QComboBox, QSpinBox, QPlainTextEdit, QTextEdit, QListWidget, QTableView {
            background-color: #131924; border: 1px solid #64748B; border-radius: 6px; padding: 6px;
            selection-background-color: #F59E0B; selection-color: #0B0E14;
        }
        QPushButton { background-color: #131924; color: #F59E0B; border: 1px solid #64748B; border-radius: 10px; padding: 8px 14px; min-height: 20px; }
        QPushButton:hover { background-color: #1B2332; border-color: #F59E0B; }
        QPushButton:pressed, QPushButton:default { background-color: #F59E0B; color: #0B0E14; }
        QPushButton#camaroPrimaryAction:enabled { background-color: #F59E0B; color: #0B0E14; border-color: #F59E0B; }
        QPushButton:disabled { background-color: #1B2332; color: #94A3B8; border-color: #334155; }
        QTabBar::tab { background-color: #131924; color: #94A3B8; padding: 10px 16px; }
        QTabBar::tab:selected { background-color: #1B2332; color: #F59E0B; border-bottom: 2px solid #F59E0B; }
        QHeaderView::section { background-color: #1B2332; color: #F1F5F9; padding: 6px; }
        QProgressBar { border: 1px solid #64748B; border-radius: 5px; text-align: center; }
        QProgressBar::chunk { background-color: #F59E0B; }
        QToolTip { background-color: #1B2332; color: #F1F5F9; border: 1px solid #64748B; }
    )CAMARO"));
    const bool smoke=argc==2&&std::string_view(argv[1])=="--self-test-ui";
    if(geteuid()==0&&!smoke){
        QMessageBox::critical(nullptr,"Droits administrateur","Ne pas exécuter cette interface graphique en root. Configurez les droits locaux sur le connecteur.");
        return 2;
    }
    Window window;
    if(smoke){
        if(!window.self_test_ui())return 2;
        QTimer::singleShot(0,&app,&QApplication::quit);return app.exec();
    }
    window.show();return app.exec();
}
