// Native replacement for the standalone Python CDPT/1 lab client.
// No vehicle adapter, discovery, fallback, automatic retry or programming support.
#include <QCoreApplication>
#include <QHostAddress>
#include <QTcpSocket>
#include <QElapsedTimer>
#include <QStringList>
#include <QByteArray>
#include <QSet>
#include <QRegularExpression>
#include <iostream>
#include <stdexcept>
#include <cmath>

namespace {
void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
bool privateAddress(const QHostAddress& host){
    bool ok=false;
    const auto ip=host.toIPv4Address(&ok);
    return ok&&host.protocol()==QAbstractSocket::IPv4Protocol&&
        ((ip&0xff000000u)==0x7f000000u||(ip&0xff000000u)==0x0a000000u||
         (ip&0xfff00000u)==0xac100000u||(ip&0xffff0000u)==0xc0a80000u);
}
bool hex(const QByteArray& p,int max){
    if(p.isEmpty()||p.size()%2||p.size()>2*max)return false;
    for(char c:p)if(!((c>='0'&&c<='9')||(c>='A'&&c<='F')))return false;
    return true;
}
void help(){
    std::cout<<"CamaroDiagCdptProbe --host <private IPv4> --port <1..65535> "
      "--bits <11|29> --rate <250000|500000> --target <functional|ecm|tcm> "
      "[--tcm] --request <hex PDU> [--request <hex PDU> ...] --timeout <seconds>\n"
      "Defaults: 127.0.0.1:35000, 11 bits, 500000, functional, 12 seconds. "
      "1-128 requests, 1-32 bytes each. Synthetic lab only. No retry.\n";
}
struct Options{
    QString host="127.0.0.1",target="functional",bits="11",rate="500000";
    quint16 port=35000;
    int timeoutMs=12000;
    bool tcm=false;
    QList<QByteArray> requests;
};
Options parse(const QStringList& args){
    Options o;QSet<QString> seen;
    for(int i=1;i<args.size();++i){
        const auto key=args[i];
        if(key=="--tcm"){
            require(!seen.contains(key),"Duplicate option");seen.insert(key);o.tcm=true;continue;
        }
        require(key=="--request"||key=="--host"||key=="--port"||key=="--bits"||
            key=="--rate"||key=="--target"||key=="--timeout","Unknown option");
        require(key=="--request"||!seen.contains(key),"Duplicate option");seen.insert(key);
        require(i+1<args.size(),"Missing option value");
        const auto value=args[++i];bool ok=false;
        if(key=="--request"){
            const auto upper=value.toUpper().toLatin1();
            require(hex(upper,32)&&o.requests.size()<128,"Invalid request or more than 128 requests");
            o.requests.append(upper);
        }else if(key=="--host")o.host=value;
        else if(key=="--bits")o.bits=value;
        else if(key=="--rate")o.rate=value;
        else if(key=="--target")o.target=value;
        else if(key=="--port"){
            const auto n=value.toUInt(&ok);require(ok&&n>0&&n<=65535,"Invalid TCP port");
            o.port=static_cast<quint16>(n);
        }else{
            const auto n=value.toDouble(&ok);
            require(ok&&std::isfinite(n)&&n>=0.1&&n<=60.0,"Invalid timeout");
            o.timeoutMs=static_cast<int>(std::ceil(n*1000.0));
        }
    }
    const QHostAddress address(o.host);
    require(privateAddress(address)&&address.toString()==o.host,"Canonical private IPv4 required");
    require(o.bits=="11"||o.bits=="29","Invalid CAN identifier width");
    require(o.rate=="250000"||o.rate=="500000","Invalid CAN rate");
    require(o.target=="functional"||o.target=="ecm"||o.target=="tcm","Invalid target");
    require(!o.requests.isEmpty(),"At least one request required");
    return o;
}
class Rpc{
    QTcpSocket socket_;
    int timeout_;
public:
    Rpc(const QHostAddress& address,quint16 port,int timeout):timeout_(timeout){
        socket_.connectToHost(address,port);
        require(socket_.waitForConnected(timeout_),"Cannot connect to explicit virtual endpoint");
    }
    QByteArray exchange(const QByteArray& command){
        require(socket_.bytesAvailable()==0,"Unexpected unsolicited virtual bytes");
        const auto wire=command+'\r';
        QElapsedTimer clock;clock.start();
        auto remaining=[&](){return static_cast<int>(qMax<qint64>(0,timeout_-clock.elapsed()));};
        require(socket_.write(wire)==wire.size(),"Virtual command write failed");
        while(socket_.bytesToWrite()>0)
            require(remaining()>0&&socket_.waitForBytesWritten(remaining()),"Virtual write deadline");
        QByteArray result;
        for(;;){
            result+=socket_.readAll();
            require(result.size()<=1024,"Oversized virtual response");
            if(result.contains('>'))break;
            require(remaining()>0&&socket_.waitForReadyRead(remaining()),"Virtual response deadline or disconnect");
        }
        require(result.endsWith("\r>")&&result.count('>')==1&&result.count('\r')==1,
            "Invalid virtual response framing");
        result.chop(2);
        for(char b:result)require(b>=32&&b<=126,"Non-ASCII virtual response");
        return result;
    }
    void expect(const QByteArray& command,const QByteArray& expected="OK"){
        const auto response=exchange(command);
        if(response!=expected)throw std::runtime_error("Unexpected virtual response: "+response.toStdString());
    }
};
}
int main(int argc,char** argv){
    QCoreApplication app(argc,argv);
    const auto args=app.arguments();
    if(args.size()==2&&args[1]=="--help"){help();return 0;}
    try{
        const auto o=parse(args);
        const bool ext=o.bits=="29";
        const QByteArray ecm=ext?"18DAF110":"000007E8",tcm=ext?"18DAF111":"000007E9";
        const QByteArray dest=o.target=="functional"?(ext?"18DB33F1":"000007DF"):
            o.target=="ecm"?(ext?"18DA10F1":"000007E0"):(ext?"18DA11F1":"000007E1");
        QList<QByteArray> sources{ecm};
        if(o.tcm||o.target=="tcm")sources.append(tcm);
        Rpc rpc(QHostAddress(o.host),o.port,o.timeoutMs);
        rpc.expect("HELLO","OK CDPT/1 SYNTHETIC ISO15765");
        rpc.expect("OPEN");
        rpc.expect("CONNECT 6 "+o.bits.toLatin1()+" "+o.rate.toLatin1());
        for(const auto& source:sources)rpc.expect("FILTER "+source);
        for(const auto& request:o.requests){
            const auto status=rpc.exchange("WRITE "+dest+" "+request);
            std::cout<<"TX "<<request.constData()<<": "<<status.constData()<<'\n';
            if(status!="OK"){
                require(status=="ERR_NOT_SUPPORTED"||status=="ERR_FAILED"||status=="ERR_NO_FLOW_CONTROL",
                    "Unexpected virtual write status");
                continue;
            }
            bool empty=false;
            for(int i=0;i<33;++i){
                const auto response=rpc.exchange("READ");
                if(response=="ERR_BUFFER_EMPTY"){empty=true;break;}
                const auto tokens=response.split(' ');
                require(i<32&&tokens.size()==3&&tokens[0]=="OK"&&sources.contains(tokens[1])&&hex(tokens[2],128),
                    "Invalid virtual response or receive queue exceeded capacity");
                std::cout<<"RX "<<tokens[1].constData()<<" "<<tokens[2].constData()<<'\n';
            }
            require(empty,"Receive queue exceeded capacity");
        }
        rpc.expect("DISCONNECT");
        rpc.expect("CLOSE");
        return 0;
    }catch(const std::exception& e){std::cerr<<"CDPT/1: "<<e.what()<<'\n';return 1;}
}
