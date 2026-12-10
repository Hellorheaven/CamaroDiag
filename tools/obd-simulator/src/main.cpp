#include "elm_session.hpp"
#include <QApplication>
#include <QComboBox>
#include <QCheckBox>
#include <QElapsedTimer>
#include <QDateTime>
#include <QFile>
#include <QFileDialog>
#include <QFormLayout>
#include <QHBoxLayout>
#include <QHostAddress>
#include <QJsonDocument>
#include <QJsonObject>
#include <QLabel>
#include <QNetworkInterface>
#include <QPlainTextEdit>
#include <QPushButton>
#include <QSpinBox>
#include <QStringList>
#include <QTcpServer>
#include <QTcpSocket>
#include <QVBoxLayout>
#include <QWidget>
#include <memory>

class Simulator final:public QWidget{
    QTcpServer server_;
    QTcpSocket* client_=nullptr;
    std::unique_ptr<cd::sim::ElmSession> session_;
    QByteArray pending_;
    bool discard_=false;
    QFile file_;
    QLabel* status_;
    QPlainTextEdit* log_;
    QComboBox* profile_;
    QSpinBox *rpm_,*temp_,*speed_;
    QCheckBox *dtc_,*tcm_;
    QElapsedTimer clock_;
    QPushButton *start_,*stop_,*export_;
    bool french_=true;
    static constexpr qint64 maxLogBytes=64*1024*1024;
    quint64 sequence_=0;
    QString tr2(const char* fr,const char* en)const{return QString::fromUtf8(french_?fr:en);}
    void event(const QString& direction,const QByteArray& data){
        const auto time=QDateTime::currentDateTimeUtc().toString(Qt::ISODateWithMs);
        QJsonObject row{{"utc",time},{"direction",direction},{"data_hex",QString::fromLatin1(data.toHex().toUpper())},
            {"text",QString::fromLatin1(data)},{"synthetic",true},
            {"sequence",QString::number(++sequence_)},{"elapsed_us",QString::number(clock_.isValid()?clock_.nsecsElapsed()/1000:0)},
            {"profile",profile_->currentIndex()==1?"RESEARCH_DIESEL":"GASOLINE"}};
        const auto line=QJsonDocument(row).toJson(QJsonDocument::Compact);
        log_->appendPlainText(QString::fromUtf8(line));
        const auto record=line+"\n";
        if(file_.isOpen()&&(file_.size()>maxLogBytes-record.size()||file_.write(record)!=record.size()||!file_.flush())){
            file_.close();status_->setText(tr2("Erreur de journalisation","Logging error"));
            stop();
        }
    }
    cd::sim::Vehicle vehicle()const{
        return {profile_->currentIndex()==1,rpm_->value(),temp_->value(),speed_->value(),dtc_->isChecked(),tcm_->isChecked()};
    }
    void fixtureEvent(const QString& kind){
        const auto v=vehicle();
        event(kind,QString("RPM=%1;COOLANT_C=%2;SPEED_KMH=%3;ENGINE_DTC=%4;TCM=%5")
            .arg(v.rpm).arg(v.coolant_c).arg(v.speed_kmh).arg(v.engine_dtc?"true":"false").arg(v.transmission?"true":"false").toLatin1());
    }
    void closeClient(){
        if(client_){auto* s=client_;client_=nullptr;s->disconnect(this);s->abort();s->deleteLater();}
        session_.reset();pending_.clear();discard_=false;
    }
    void stop(){
        server_.close();closeClient();file_.close();start_->setEnabled(true);stop_->setEnabled(false);
        profile_->setEnabled(true);export_->setEnabled(true);
    }
    void start(){
        if(!file_.isOpen()){
            status_->setText(tr2("Choisir un fichier JSONL avant de démarrer.","Choose a JSONL file before starting."));
            return;
        }
        if(!server_.listen(QHostAddress::AnyIPv4,35000)){
            status_->setText(server_.errorString());return;
        }
        QStringList addresses;
        for(const auto& a:QNetworkInterface::allAddresses())
            if(a.protocol()==QAbstractSocket::IPv4Protocol&&!a.isLoopback())addresses<<a.toString();
        status_->setText(tr2("Écoute Wi-Fi port 35000 — IP : ","Wi-Fi listening on port 35000 — IP: ")+addresses.join(", "));
        start_->setEnabled(false);stop_->setEnabled(true);profile_->setEnabled(false);export_->setEnabled(false);
        clock_.start();
        fixtureEvent("FIXTURE_INITIAL");
        if(server_.isListening())event("EVENT","LISTENING_SIMULATION_ONLY");
    }
    void accept(){
        while(server_.hasPendingConnections()){
            auto* s=server_.nextPendingConnection();
            if(client_){s->abort();s->deleteLater();continue;}
            client_=s;session_=std::make_unique<cd::sim::ElmSession>();
            pending_.clear();discard_=false;
            s->setReadBufferSize(8192);
            connect(s,&QTcpSocket::disconnected,this,[this,s]{
                if(client_==s){client_=nullptr;session_.reset();pending_.clear();discard_=false;event("EVENT","DISCONNECTED");}
                s->deleteLater();
            });
            event("EVENT","CONNECTED");
            if(client_!=s)return;
            connect(s,&QTcpSocket::readyRead,this,[this,s]{
                if(client_!=s)return;
                const auto data=s->readAll();
                event("RX_TCP",data);
                if(client_!=s)return;
                for(char ch:data){
                    if(ch=='\n')continue;
                    if(ch=='\r'){
                        const auto reply=discard_?QByteArray("?\r>"):QByteArray::fromStdString(session_->exchange(pending_.toStdString(),vehicle()));
                        pending_.clear();discard_=false;
                        if(s->bytesToWrite()>65536){closeClient();return;}
                        event("TX_QUEUED_INTENT",reply);
                        if(client_!=s)return;
                        if(s->write(reply)!=reply.size()){
                            event("EVENT","SOCKET_WRITE_FAILED");
                            closeClient();return;
                        }
                    }else if(!discard_){
                        if(pending_.size()>=512){pending_.clear();discard_=true;}
                        else pending_+=ch;
                    }
                }
            });
        }
    }
public:
    explicit Simulator(bool french):french_(french){
        setWindowTitle("CamaroDiag OBD Simulator 0.1");
        setMinimumSize(720,520);
        auto* layout=new QVBoxLayout(this);
        auto* warning=new QLabel(tr2("BANC VIRTUEL UNIQUEMENT — aucun véhicule ni adaptateur physique.",
            "VIRTUAL BENCH ONLY — no vehicle or physical adapter."));
        warning->setWordWrap(true);layout->addWidget(warning);
        auto* form=new QFormLayout;
        profile_=new QComboBox;
        profile_->addItems({tr2("Essence fictif","Synthetic gasoline"),
            tr2("Diesel de recherche (annonce TID synthétique)","Research diesel (synthetic TID advertisement)")});
        rpm_=new QSpinBox;rpm_->setRange(0,8000);rpm_->setValue(800);
        temp_=new QSpinBox;temp_->setRange(-40,215);temp_->setValue(90);
        speed_=new QSpinBox;speed_->setRange(0,255);
        form->addRow(tr2("Profil","Profile"),profile_);
        form->addRow(tr2("Régime (tr/min)","Engine speed (rpm)"),rpm_);
        form->addRow(tr2("Température (°C)","Temperature (°C)"),temp_);
        form->addRow(tr2("Vitesse (km/h)","Speed (km/h)"),speed_);
        dtc_=new QCheckBox(tr2("Défaut fictif P0300","Synthetic fault P0300"));
        tcm_=new QCheckBox(tr2("Second ECU fictif — transmission","Second synthetic ECU — transmission"));
        form->addRow(dtc_);form->addRow(tcm_);
        for(auto* spin:{rpm_,temp_,speed_})connect(spin,qOverload<int>(&QSpinBox::valueChanged),this,[this](int){if(server_.isListening())fixtureEvent("FIXTURE_CHANGE");});
        for(auto* check:{dtc_,tcm_})connect(check,&QCheckBox::toggled,this,[this](bool){if(server_.isListening())fixtureEvent("FIXTURE_CHANGE");});
        layout->addLayout(form);
        auto* buttons=new QHBoxLayout;
        export_=new QPushButton(tr2("Choisir le journal JSONL","Choose JSONL log"));
        start_=new QPushButton(tr2("Démarrer","Start"));
        stop_=new QPushButton(tr2("Arrêter","Stop"));stop_->setEnabled(false);
        for(auto* b:{export_,start_,stop_})buttons->addWidget(b);
        layout->addLayout(buttons);
        status_=new QLabel(tr2("Arrêté — choisir le journal","Stopped — choose log"));
        status_->setWordWrap(true);layout->addWidget(status_);
        log_=new QPlainTextEdit;log_->setReadOnly(true);log_->setMaximumBlockCount(2000);layout->addWidget(log_);
        connect(export_,&QPushButton::clicked,this,[this]{
            const auto path=QFileDialog::getSaveFileName(this,tr2("Journal de banc","Bench log"),"camarodiag-simulator.jsonl","JSONL (*.jsonl)");
            if(path.isEmpty())return;
            file_.close();file_.setFileName(path);
            if(!file_.open(QIODevice::WriteOnly|QIODevice::NewOnly))status_->setText(file_.errorString());
            else {sequence_=0;status_->setText(path);}
        });
        connect(start_,&QPushButton::clicked,this,[this]{start();});
        connect(stop_,&QPushButton::clicked,this,[this]{stop();status_->setText(tr2("Arrêté","Stopped"));});
        connect(&server_,&QTcpServer::newConnection,this,[this]{accept();});
    }
    ~Simulator() override{stop();}
};
int main(int argc,char** argv){
    QApplication app(argc,argv);
    Simulator gui(!app.arguments().contains("--en"));
    gui.show();
    return app.exec();
}
