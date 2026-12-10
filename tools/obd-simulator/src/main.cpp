#include "elm_session.hpp"
#include "cdpt_session.hpp"
#include "slcan_session.hpp"
#include "vci_session.hpp"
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
#include <QTimer>
#include <QVBoxLayout>
#include <QWidget>
#include <memory>

class Simulator final:public QWidget{
    friend struct SimulatorTest;
    const quint16 requestedPort_;
    QTcpServer server_;
    QTcpSocket* client_=nullptr;
    std::unique_ptr<cd::sim::ElmSession> session_;
    std::unique_ptr<cd::sim::CdptSession> cdpt_;
    std::unique_ptr<cd::sim::SlcanSession> slcan_;
    std::unique_ptr<cd::sim::VciSession> vci_;
    QByteArray pending_,queued_,scheduledReply_;
    QTimer replyTimer_;
    static constexpr int maxQueuedBytes=8192;
    QFile file_;
    QLabel* status_;
    QPlainTextEdit* log_;
    QComboBox* profile_;
    QComboBox* endpoint_;
    QComboBox* bus_;
    QComboBox* interface_;
    QComboBox* fault_;
    QComboBox* linkFault_;
    QSpinBox* delay_;
    QHostAddress boundAddress_;
    int boundPrefix_=0;
    QSpinBox *rpm_,*temp_,*speed_;
    QCheckBox *dtc_,*tcm_;
    QElapsedTimer clock_;
    QPushButton *start_,*stop_,*export_;
    bool french_=true;
    static constexpr qint64 maxLogBytes=64*1024*1024;
    quint64 sequence_=0;
    QString tr2(const char* fr,const char* en)const{return QString::fromUtf8(french_?fr:en);}
    static bool privateIpv4(const QHostAddress& a){
        if(a.protocol()!=QAbstractSocket::IPv4Protocol)return false;
        const auto ip=a.toIPv4Address();
        return (ip&0xff000000u)==0x0a000000u||(ip&0xfff00000u)==0xac100000u||
            (ip&0xffff0000u)==0xc0a80000u;
    }
    void refreshEndpoints(){
        endpoint_->clear();
        endpoint_->addItem(tr2("Local uniquement (127.0.0.1)","Local only (127.0.0.1)"),QString("127.0.0.1/8"));
        for(const auto& iface:QNetworkInterface::allInterfaces()){
            if(!iface.flags().testFlag(QNetworkInterface::IsUp)||
                iface.flags().testFlag(QNetworkInterface::IsLoopBack))continue;
            for(const auto& entry:iface.addressEntries()){
                const auto a=entry.ip();const auto prefix=entry.prefixLength();
                if(!privateIpv4(a)||prefix<1||prefix>32)continue;
                const auto cidr=a.toString()+"/"+QString::number(prefix);
                if(endpoint_->findData(cidr)<0)endpoint_->addItem(iface.humanReadableName()+" — "+cidr,cidr);
            }
        }
    }
    bool endpointStillPresent()const{
        if(boundAddress_==QHostAddress(QHostAddress::LocalHost))return true;
        for(const auto& iface:QNetworkInterface::allInterfaces()){
            if(!iface.flags().testFlag(QNetworkInterface::IsUp))continue;
            for(const auto& entry:iface.addressEntries())
                if(entry.ip()==boundAddress_&&entry.prefixLength()==boundPrefix_)return true;
        }
        return false;
    }
    bool admits(const QHostAddress& peer)const{
        if(!endpointStillPresent())return false;
        if(boundAddress_==QHostAddress(QHostAddress::LocalHost))return peer.isLoopback();
        return privateIpv4(peer)&&peer.isInSubnet(boundAddress_,boundPrefix_);
    }
    void event(const QString& direction,const QByteArray& data){
        const auto time=QDateTime::currentDateTimeUtc().toString(Qt::ISODateWithMs);
        QJsonObject row{{"utc",time},{"direction",direction},{"data_hex",QString::fromLatin1(data.toHex().toUpper())},
            {"text",QString::fromLatin1(data)},{"synthetic",true},
            {"sequence",QString::number(++sequence_)},{"elapsed_us",QString::number(clock_.isValid()?clock_.nsecsElapsed()/1000:0)},
            {"profile",profile_->currentIndex()==1?"RESEARCH_DIESEL":"GASOLINE"},
            {"interface",interface_->currentIndex()==0?"ELM327":interface_->currentIndex()==1?"STN":interface_->currentIndex()==2?"J2534":interface_->currentIndex()==3?"SLCAN":"VCI"},{"bus_profile",bus_->currentIndex()}};
        const auto line=QJsonDocument(row).toJson(QJsonDocument::Compact);
        log_->appendPlainText(QString::fromUtf8(line));
        const auto record=line+"\n";
        if(file_.isOpen()&&(file_.size()>maxLogBytes-record.size()||file_.write(record)!=record.size()||!file_.flush())){
            file_.close();status_->setText(tr2("Erreur de journalisation","Logging error"));
            stop();
        }
    }
    cd::sim::Vehicle vehicle()const{
        return {profile_->currentIndex()==1,rpm_->value(),temp_->value(),speed_->value(),dtc_->isChecked(),tcm_->isChecked(),static_cast<cd::sim::Fault>(fault_->currentIndex())};
    }
    const char* linkFaultName()const{
        switch(linkFault_->currentIndex()){
            case 1:return "SILENT";
            case 2:return "DISCONNECT";
            default:return "NONE";
        }
    }
    void fixtureEvent(const QString& kind){
        const auto v=vehicle();
        event(kind,QString("RPM=%1;COOLANT_C=%2;SPEED_KMH=%3;ENGINE_DTC=%4;TCM=%5;FAULT=%6;DELAY_MS=%7;LINK_FAULT=%8")
            .arg(v.rpm).arg(v.coolant_c).arg(v.speed_kmh).arg(v.engine_dtc?"true":"false").arg(v.transmission?"true":"false").arg(cd::sim::fault_name(v.fault)).arg(delay_->value()).arg(linkFaultName()).toLatin1());
    }
    void clearClientWork(){
        replyTimer_.stop();scheduledReply_.clear();queued_.clear();pending_.clear();session_.reset();cdpt_.reset();slcan_.reset();vci_.reset();
    }
    void closeClient(){
        if(client_){auto* s=client_;client_=nullptr;s->disconnect(this);s->abort();s->deleteLater();}
        clearClientWork();
    }
    void stop(){
        server_.close();closeClient();file_.close();start_->setEnabled(true);stop_->setEnabled(false);
        profile_->setEnabled(true);interface_->setEnabled(true);bus_->setEnabled(true);endpoint_->setEnabled(true);export_->setEnabled(true);
    }
    void start(){
        if(interface_->currentIndex()>=2&&bus_->currentIndex()>=1&&bus_->currentIndex()<=5){
            status_->setText(tr2("Ce profil exige AUTO ou CAN classique.","This profile requires AUTO or classic CAN."));return;
        }
        if(!file_.isOpen()){
            status_->setText(tr2("Choisir un fichier JSONL avant de démarrer.","Choose a JSONL file before starting."));
            return;
        }
        const auto choice=endpoint_->currentData().toString().split('/');
        if(choice.size()!=2){status_->setText(tr2("Adresse invalide","Invalid address"));return;}
        boundAddress_=QHostAddress(choice[0]);boundPrefix_=choice[1].toInt();
        if(!endpointStillPresent()||!server_.listen(boundAddress_,requestedPort_)){
            status_->setText(tr2("Liaison indisponible : ","Link unavailable: ")+server_.errorString());return;
        }
        status_->setText(tr2("Banc TCP — ","TCP bench — ")+boundAddress_.toString()+":"+QString::number(server_.serverPort()));
        start_->setEnabled(false);stop_->setEnabled(true);profile_->setEnabled(false);interface_->setEnabled(false);bus_->setEnabled(false);endpoint_->setEnabled(false);export_->setEnabled(false);
        clock_.start();
        fixtureEvent("FIXTURE_INITIAL");
        if(server_.isListening())event("EVENT","LISTENING_SIMULATION_ONLY");
    }
    bool writeReply(QTcpSocket* s,const QByteArray& reply){
        if(client_!=s)return false;
        if(!admits(s->peerAddress())){event("EVENT","LINK_LOST");stop();return false;}
        if(s->bytesToWrite()>65536){event("EVENT","SOCKET_BACKPRESSURE_LIMIT");closeClient();return false;}
        if(s->write(reply)!=reply.size()){
            event("EVENT","SOCKET_WRITE_FAILED");closeClient();return false;
        }
        event("EVENT","SOCKET_WRITE_QUEUED");
        return client_==s;
    }
    void pump(QTcpSocket* s){
        if(client_!=s||replyTimer_.isActive())return;
        while(client_==s&&!queued_.isEmpty()){
            const auto cr=queued_.indexOf('\r');
            const auto chunk=cr<0?queued_:queued_.left(cr+1);
            queued_.remove(0,chunk.size());
            bool complete=false;
            for(char ch:chunk){
                if(ch=='\n'&&pending_.isEmpty())continue;
                if(ch=='\r'){complete=true;break;}
                if(pending_.size()>=512){
                    event("EVENT","RX_OVERSIZE_PREFIX_LIMIT");closeClient();return;
                }
                pending_+=ch;
            }
            if(!complete)continue;
            const auto raw=pending_;
            pending_.clear();
            event("RX_COMMAND",raw+'\r');
            if(client_!=s)return;
            if(linkFault_->currentIndex()==1){
                event("RX_DROPPED",QByteArray());continue;
            }
            if(linkFault_->currentIndex()==2){
                event("CLIENT_DISCONNECT_INJECTED",QByteArray());
                if(client_==s){event("EVENT","DISCONNECTED");closeClient();}
                return;
            }
            const auto reply=QByteArray::fromStdString(vci_?vci_->exchange(raw.toStdString(),vehicle()):slcan_?slcan_->exchange(raw.toStdString(),vehicle()):cdpt_?cdpt_->exchange(raw.toStdString(),vehicle()):session_->exchange(raw.toStdString(),vehicle()));
            const int delay=delay_->value();
            event("TX_QUEUED_INTENT",reply);
            if(client_!=s)return;
            if(delay>0){
                event("TX_DELAY_MS",QByteArray::number(delay));
                if(client_!=s)return;
                scheduledReply_=reply;
                replyTimer_.start(delay);
                return;
            }
            if(!writeReply(s,reply))return;
        }
    }
    void readAvailable(QTcpSocket* s){
        if(client_!=s)return;
        if(!admits(s->peerAddress())){stop();status_->setText(tr2("Liaison perdue","Link lost"));return;}
        const auto data=s->readAll();
        if(data.isEmpty())return;
        event("RX_TCP",data);
        if(client_!=s)return;
        if(data.size()>maxQueuedBytes-queued_.size()){
            event("EVENT","RX_QUEUE_LIMIT");closeClient();return;
        }
        queued_+=data;
        pump(s);
    }
    void accept(){
        while(server_.hasPendingConnections()){
            auto* s=server_.nextPendingConnection();
            if(client_||!admits(s->peerAddress())){s->abort();s->deleteLater();continue;}
            clearClientWork();
            client_=s;
            const auto protocol=static_cast<unsigned>(bus_->currentIndex());
            if(interface_->currentIndex()==2)cdpt_=std::make_unique<cd::sim::CdptSession>(protocol);
            else if(interface_->currentIndex()==3)slcan_=std::make_unique<cd::sim::SlcanSession>(protocol);
            else if(interface_->currentIndex()==4)vci_=std::make_unique<cd::sim::VciSession>(protocol);
            else session_=std::make_unique<cd::sim::ElmSession>(protocol,interface_->currentIndex()==1);
            s->setReadBufferSize(maxQueuedBytes);
            connect(s,&QTcpSocket::disconnected,this,[this,s]{
                if(client_==s){client_=nullptr;clearClientWork();event("EVENT","DISCONNECTED");}
                s->deleteLater();
            });
            event("EVENT","CONNECTED");
            if(client_!=s)return;
            connect(s,&QTcpSocket::readyRead,this,[this,s]{readAvailable(s);});
            if(s->bytesAvailable()>0)readAvailable(s);
        }
    }
public:
    explicit Simulator(bool french,quint16 port=35000):requestedPort_(port),french_(french){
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
        interface_=new QComboBox;
        interface_->addItems({"ELM327",tr2("STN / OBDLink — sous-ensemble","STN / OBDLink — subset"),"J2534 — CDPT/1 virtual ISO15765","SLCAN / LAWICEL — virtual subset","VCI — CDVCI/1 virtual CAN"});
        form->addRow(tr2("Interface simulée","Simulated interface"),interface_);
        auto* cdptNotice=new QLabel(tr2("CDPT/1 : protocole de banc CamaroDiag, client dédié requis ; aucune DLL PassThru native.","CDPT/1: CamaroDiag bench protocol, dedicated client required; no native PassThru DLL."));
        cdptNotice->setWordWrap(true);cdptNotice->hide();form->addRow(cdptNotice);
        auto* slcanNotice=new QLabel(tr2("SLCAN ASCII sur TCP : banc CAN fictif, pas de port série ni de CAN physique.","SLCAN ASCII over TCP: synthetic CAN bench, no serial port or physical CAN."));
        slcanNotice->setWordWrap(true);slcanNotice->hide();form->addRow(slcanNotice);
        auto* vciNotice=new QLabel(tr2("CDVCI/1 : protocole de banc CamaroDiag, sans compatibilité VCI constructeur annoncée.","CDVCI/1: CamaroDiag lab protocol, no claimed OEM VCI compatibility."));
        vciNotice->setWordWrap(true);vciNotice->hide();form->addRow(vciNotice);
        connect(interface_,qOverload<int>(&QComboBox::currentIndexChanged),vciNotice,[vciNotice](int index){vciNotice->setVisible(index==4);});
        connect(interface_,qOverload<int>(&QComboBox::currentIndexChanged),slcanNotice,[slcanNotice](int index){slcanNotice->setVisible(index==3);});
        connect(interface_,qOverload<int>(&QComboBox::currentIndexChanged),cdptNotice,[cdptNotice](int index){cdptNotice->setVisible(index==2);});
        bus_=new QComboBox;
        bus_->addItems({"AUTO (ELM 1–9)","1 — SAE J1850 PWM","2 — SAE J1850 VPW",
            "3 — ISO 9141-2","4 — ISO 14230-4 Slow Init","5 — ISO 14230-4 Fast Init",
            "6 — CAN 11-bit / 500 kbit/s","7 — CAN 29-bit / 500 kbit/s",
            "8 — CAN 11-bit / 250 kbit/s","9 — CAN 29-bit / 250 kbit/s"});
        form->addRow(tr2("Bus simulé ELM327","ELM327 simulated bus"),bus_);
        endpoint_=new QComboBox;
        refreshEndpoints();
        auto* refresh=new QPushButton(tr2("Actualiser les adresses","Refresh addresses"));
        auto* networkRow=new QHBoxLayout;
        networkRow->addWidget(endpoint_);networkRow->addWidget(refresh);
        form->addRow(tr2("Liaison TCP privée","Private TCP link"),networkRow);
        connect(refresh,&QPushButton::clicked,this,[this]{if(!server_.isListening())refreshEndpoints();});
        form->addRow(tr2("Régime (tr/min)","Engine speed (rpm)"),rpm_);
        form->addRow(tr2("Température (°C)","Temperature (°C)"),temp_);
        form->addRow(tr2("Vitesse (km/h)","Speed (km/h)"),speed_);
        dtc_=new QCheckBox(tr2("Défaut fictif P0300","Synthetic fault P0300"));
        tcm_=new QCheckBox(tr2("Second ECU fictif — transmission","Second synthetic ECU — transmission"));
        form->addRow(dtc_);form->addRow(tcm_);
        fault_=new QComboBox;
        fault_->addItems({tr2("Communication normale","Normal communication"),
            "NO DATA","BUS ERROR","UNABLE TO CONNECT","STOPPED"});
        form->addRow(tr2("Défaut de communication fictif","Synthetic communication fault"),fault_);
        connect(fault_,qOverload<int>(&QComboBox::currentIndexChanged),this,[this](int){
            if(server_.isListening())fixtureEvent("FIXTURE_CHANGE");
        });
        delay_=new QSpinBox;delay_->setRange(0,10000);delay_->setSingleStep(100);delay_->setSuffix(" ms");
        form->addRow(tr2("Délai de réponse","Reply delay"),delay_);
        linkFault_=new QComboBox;
        linkFault_->addItems({tr2("Liaison normale","Normal transport"),
            tr2("Silence — aucun octet","Silence — no bytes"),tr2("Déconnexion à la requête","Disconnect on request")});
        form->addRow(tr2("Interruption fictive","Synthetic interruption"),linkFault_);
        connect(linkFault_,qOverload<int>(&QComboBox::currentIndexChanged),this,[this](int){
            if(server_.isListening())fixtureEvent("FIXTURE_CHANGE");
        });
        replyTimer_.setSingleShot(true);
        replyTimer_.setTimerType(Qt::PreciseTimer);
        connect(&replyTimer_,&QTimer::timeout,this,[this]{
            auto* s=client_;
            if(!s)return;
            const auto reply=scheduledReply_;scheduledReply_.clear();
            if(writeReply(s,reply))pump(s);
        });
        for(auto* spin:{rpm_,temp_,speed_,delay_})connect(spin,qOverload<int>(&QSpinBox::valueChanged),this,[this](int){if(server_.isListening())fixtureEvent("FIXTURE_CHANGE");});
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
        auto* watchdog=new QTimer(this);
        connect(watchdog,&QTimer::timeout,this,[this]{
            if(server_.isListening()&&!endpointStillPresent()){
                event("EVENT","LINK_LOST");stop();status_->setText(tr2("Liaison perdue","Link lost"));
            }
        });
        watchdog->start(500);
    }
    ~Simulator() override{stop();}
};
#ifndef CAMARODIAG_SIM_WIDGET_TEST
int main(int argc,char** argv){
    QApplication app(argc,argv);
    Simulator gui(!app.arguments().contains("--en"));
    gui.show();
    return app.exec();
}

#endif
