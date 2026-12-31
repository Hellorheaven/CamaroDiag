// Real loopback TCP and Qt timer integration. No adapter or vehicle access.
#define CAMARODIAG_SIM_WIDGET_TEST
#include "../src/main.cpp"
#include <QCoreApplication>
#include <QEventLoop>
#include <QTemporaryDir>
#include <QThread>
#include <QProcess>
#include <functional>
#include <iostream>
#include <stdexcept>

namespace {
void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
bool until(const std::function<bool()>& condition,int limit=3000){
    QElapsedTimer clock;clock.start();
    while(!condition()&&clock.elapsed()<limit){
        QCoreApplication::processEvents(QEventLoop::AllEvents,10);
        QThread::msleep(1);
    }
    return condition();
}
void send(QTcpSocket& socket,const QByteArray& data){
    require(socket.write(data)==data.size(),"client write");
}
QByteArray readPrompts(QTcpSocket& socket,int count){
    QByteArray result;
    require(until([&]{result+=socket.readAll();return result.count('>')>=count;}),
        "reply timeout");
    require(result.count('>')==count,"extra reply");
    return result;
}
}

struct SimulatorTest{
    static void open(Simulator& gui,const QString& path){
        gui.file_.setFileName(path);
        require(gui.file_.open(QIODevice::WriteOnly|QIODevice::NewOnly),"open capture");
        gui.start();
        require(gui.server_.isListening(),"listener not started");
    }
    static void connectClient(Simulator& gui,QTcpSocket& socket){
        socket.connectToHost(QHostAddress::LocalHost,gui.server_.serverPort());
        require(until([&]{return socket.state()==QAbstractSocket::ConnectedState&&gui.client_;}),
            "connection timeout");
    }
    static QByteArray saved(const QString& path){
        QFile file(path);require(file.open(QIODevice::ReadOnly),"read capture");return file.readAll();
    }
    static void run(const QString& probe,const QString& cdptProbe){
        QTemporaryDir dir;require(dir.isValid(),"temporary capture");
        Simulator gui(false,0);
        const auto first=dir.filePath("first.jsonl");
        open(gui,first);
        QTcpSocket socket;
        connectClient(gui,socket);
        send(socket,"ATE0\rATS0\r");
        require(readPrompts(socket,2)=="ATE0\rOK\r>OK\r>","setup");
        gui.rpm_->setValue(1500);gui.delay_->setValue(600);
        QElapsedTimer elapsed;elapsed.start();
        send(socket,"010C\r");
        require(until([&]{return gui.replyTimer_.isActive();}),"delay was not armed");
        gui.rpm_->setValue(2000);gui.delay_->setValue(0);
        send(socket,"010C\r");
        require(readPrompts(socket,2)=="410C1770\r>410C1F40\r>","ordered snapshot replies");
        require(elapsed.elapsed()>=550,"reply too early");
        gui.linkFault_->setCurrentIndex(1);
        send(socket,"ATE1\r");
        require(until([&]{return gui.log_->toPlainText().contains("RX_DROPPED");}),"missing drop");
        require(!until([&]{return socket.bytesAvailable()>0;},200),"silent drop emitted bytes");
        gui.linkFault_->setCurrentIndex(0);
        send(socket,"ATI\r");
        require(readPrompts(socket,1)=="ELM327 v1.5\r>","drop changed echo state");
        gui.linkFault_->setCurrentIndex(2);
        send(socket,"010C\r");
        require(until([&]{return socket.state()==QAbstractSocket::UnconnectedState&&!gui.client_;}),
            "injected disconnect");
        require(gui.server_.isListening(),"disconnect killed listener");
        gui.linkFault_->setCurrentIndex(0);
        QTcpSocket second;
        connectClient(gui,second);
        send(second,"ATI\r");
        require(readPrompts(second,1)=="ATI\rELM327 v1.5\r>","new session state");
        gui.delay_->setValue(10000);
        send(second,"ATI\r");
        require(until([&]{return gui.replyTimer_.isActive();}),"long delay not armed");
        gui.stop();
        require(!gui.replyTimer_.isActive()&&!gui.client_,"stop left pending reply");
        require(until([&]{return second.state()==QAbstractSocket::UnconnectedState;}),"stop did not close socket");
        require(second.readAll().isEmpty(),"cancelled reply was transmitted");
        const auto log=saved(first);
        require(log.contains("\"direction\":\"TX_DELAY_MS\""),"delay evidence");
        require(log.contains("\"direction\":\"RX_DROPPED\""),"drop evidence");
        require(log.contains("\"direction\":\"CLIENT_DISCONNECT_INJECTED\""),"disconnect evidence");
        const auto next=dir.filePath("next.jsonl");
        gui.delay_->setValue(0);
        open(gui,next);
        QTcpSocket third;connectClient(gui,third);
        send(third,"ATI\r");
        require(readPrompts(third,1)=="ATI\rELM327 v1.5\r>","restarted session");
        gui.stop();
        require(until([&]{return third.state()==QAbstractSocket::UnconnectedState;}),"old session closed");
        gui.interface_->setCurrentIndex(3);
        gui.bus_->setCurrentIndex(1);
        const auto cdpt=dir.filePath("cdpt.jsonl");
        gui.file_.setFileName(cdpt);
        require(gui.file_.open(QIODevice::WriteOnly|QIODevice::NewOnly),"open CDPT capture");
        gui.start();
        require(!gui.server_.isListening(),"SLCAN accepted incompatible legacy bus");
        gui.interface_->setCurrentIndex(2);
        gui.bus_->setCurrentIndex(6);
        gui.start();
        require(gui.server_.isListening(),"CDPT listener not started");
        QTcpSocket fourth;connectClient(gui,fourth);
        send(fourth,"HELLO\rOPEN\rCONNECT 6 11 500000\rFILTER 000007E8\rWRITE 000007DF 010C\rREAD\r"
            "WRITE 000007E0 22F1A0\rREAD\r"
            "WRITE 000007E0 2EF1A05AA5\rREAD\r"
            "WRITE 000007E0 22F1A0\rREAD\r"
            "WRITE 000007E0 2EF1A00000\rREAD\r"
            "WRITE 000007E0 22F1A0\rREAD\r");
        require(readPrompts(fourth,16)=="OK CDPT/1 SYNTHETIC ISO15765\r>OK\r>OK\r>OK\r>OK\r>OK 000007E8 410C1F40\r>"
            "OK\r>OK 000007E8 62F1A00000\r>"
            "OK\r>OK 000007E8 6EF1A0\r>"
            "OK\r>OK 000007E8 62F1A05AA5\r>"
            "OK\r>OK 000007E8 6EF1A0\r>"
            "OK\r>OK 000007E8 62F1A00000\r>","CDPT read/write/readback/restore over Qt TCP");
        gui.stop();
        require(saved(cdpt).contains("\"interface\":\"J2534\""),"CDPT capture identity");
        require(until([&]{return fourth.state()==QAbstractSocket::UnconnectedState;}),"CDPT session closed");
        // Exercise the real native replacement, including the refused
        // Mode 08 request. No physical adapter or external network.
        for(int bits:{11,29}){
            gui.bus_->setCurrentIndex(bits==11?6:7);
            const auto capture=dir.filePath(QString("cdpt-probe-%1.jsonl").arg(bits));
            open(gui,capture);
            QProcess client;
            client.start(cdptProbe,{"--host","127.0.0.1","--port",QString::number(gui.server_.serverPort()),
                "--bits",QString::number(bits),"--request","010c","--request","0802","--request","0902"});
            require(client.waitForStarted(3000),"native CDPT probe process start");
            if(!until([&]{return client.state()==QProcess::NotRunning;},12000)){
                client.kill();client.waitForFinished(1000);
                throw std::runtime_error("native CDPT probe timed out");
            }
            if(client.exitStatus()!=QProcess::NormalExit||client.exitCode()!=0)
                throw std::runtime_error("native CDPT probe failed: "+client.readAllStandardError().toStdString());
            const auto output=client.readAllStandardOutput();
            require(output.contains(bits==11?"RX 000007E8 410C1F40":"RX 18DAF110 410C1F40"),"native CDPT read");
            require(output.count("TX 0802: ERR_NOT_SUPPORTED")==1,"native CDPT refusal without retry");
            require(output.contains("4902013147315A5A5A5A5A304330303030303031"),"native CDPT VIN");
            gui.stop();
        }
        gui.bus_->setCurrentIndex(6);
        gui.interface_->setCurrentIndex(3);
        const auto slcan=dir.filePath("slcan.jsonl");
        open(gui,slcan);
        QTcpSocket fifth;connectClient(gui,fifth);
        const QByteArray expected="\r\rz\rt7E8504410C1F40\r\a";
        QByteArray received;
        send(fifth,"S6\rO\rt7DF302010C\rt7DF3020802\r");
        require(until([&]{received+=fifth.readAll();return received.size()>=expected.size();}),"SLCAN reply deadline");
        require(received==expected,"SLCAN dispatch without ELM prompt");
        gui.stop();
        require(saved(slcan).contains("\"interface\":\"SLCAN\""),"SLCAN capture identity");
        require(until([&]{return fifth.state()==QAbstractSocket::UnconnectedState;}),"SLCAN session closed");
        gui.interface_->setCurrentIndex(4);
        const auto vci=dir.filePath("vci.jsonl");
        open(gui,vci);
        QTcpSocket sixth;connectClient(gui,sixth);
        send(sixth,"HELLO\rOPEN 11 500000\rFRAME t7DF302010C\rFRAME t7DF3020803\rSTATUS\r");
        require(readPrompts(sixth,5)=="OK CDVCI/1 SYNTHETIC CAN\r>OK\r>OK FRAME 1 1 t7E8504410C1F40\r>ERR_FRAME_REFUSED\r>OK OPEN SEQUENCE=2\r>","VCI dispatch");
        gui.stop();
        require(saved(vci).contains("\"interface\":\"VCI\""),"VCI capture identity");
        require(until([&]{return sixth.state()==QAbstractSocket::UnconnectedState;}),"VCI session closed");
        for(int bits:{11,29}){
            gui.bus_->setCurrentIndex(bits==11?6:7);
            open(gui,dir.filePath(QString("probe-%1.jsonl").arg(bits)));
            QProcess client;
            client.start(probe,{"--host","127.0.0.1","--port",QString::number(gui.server_.serverPort()),
                "--bits",QString::number(bits),"--rate","500000","--isolated"});
            require(client.waitForStarted(3000),"native VCI probe process start");
            if(!until([&]{return client.state()==QProcess::NotRunning;},12000)){
                client.kill();client.waitForFinished(1000);
                throw std::runtime_error("native VCI probe timed out");
            }
            if(client.exitStatus()!=QProcess::NormalExit||client.exitCode()!=0)
                throw std::runtime_error("native VCI probe failed: "+client.readAllStandardError().toStdString());
            require(client.readAllStandardOutput().contains("PASS SYNTHETIC ONLY"),"native probe result");
            gui.stop();
        }



    }
};

int main(int argc,char** argv){
    QApplication app(argc,argv);
    try{require(argc==3,"native probe paths required");SimulatorTest::run(QString::fromLocal8Bit(argv[1]),QString::fromLocal8Bit(argv[2]));return 0;}
    catch(const std::exception& e){std::cerr<<e.what()<<'\n';return 1;}
}
