// Read-only synthetic CDVCI/1 native probe. Qt network only; no real adapter.
#include <QCoreApplication>
#include <QHostAddress>
#include <QTcpSocket>
#include <QElapsedTimer>
#include <QStringList>
#include <QByteArray>
#include <iostream>
#include <stdexcept>
#include <string>

namespace {
void require(bool ok,const char* why){if(!ok)throw std::runtime_error(why);}
bool privateAddress(const QHostAddress& host){
    bool ok=false;
    const auto ip=host.toIPv4Address(&ok);
    return ok&&host.protocol()==QAbstractSocket::IPv4Protocol&&
        ((ip&0xff000000u)==0x7f000000u||(ip&0xff000000u)==0x0a000000u||
         (ip&0xfff00000u)==0xac100000u||(ip&0xffff0000u)==0xc0a80000u);
}
class Rpc{
    QTcpSocket socket_;
public:
    Rpc(const QHostAddress& address,quint16 port){
        socket_.connectToHost(address,port);
        require(socket_.waitForConnected(3000),"Cannot connect to explicit virtual endpoint");
    }
    QByteArray exchange(const QByteArray& command){
        require(socket_.bytesAvailable()==0,"Unexpected unsolicited virtual bytes");
        const auto wire=command+'\r';
        QElapsedTimer clock;clock.start();
        auto remaining=[&](){return static_cast<int>(qMax<qint64>(0,3000-clock.elapsed()));};
        require(socket_.write(wire)==wire.size(),"Virtual command write failed");
        while(socket_.bytesToWrite()>0){
            require(remaining()>0&&socket_.waitForBytesWritten(remaining()),"Virtual write deadline");
        }
        QByteArray result;
        for(;;){
            result+=socket_.readAll();
            require(result.size()<=2048,"Oversized virtual response");
            if(result.contains('>'))break;
            require(remaining()>0&&socket_.waitForReadyRead(remaining()),"Virtual response deadline");
        }
        require(result.endsWith("\r>")&&result.count('>')==1&&result.count('\r')==1,"Invalid virtual response framing");
        result.chop(2);
        for(char b:result)require(b>=32&&b<=126,"Non-ASCII virtual response");
        return result;
    }
    void expect(const QByteArray& command,const QByteArray& expected){
        const auto response=exchange(command);
        if(response!=expected)throw std::runtime_error("Unexpected virtual response: "+response.toStdString());
    }
};
QByteArray ecmPdu(const QByteArray& line,const QByteArray& source){
    require(line.startsWith(source)&&line.size()>source.size(),"Unexpected virtual CAN source");
    const auto dlc=line[source.size()]-'0';
    require(dlc>=1&&dlc<=8&&line.size()==source.size()+1+2*dlc,"Invalid virtual DLC");
    const auto hex=line.mid(source.size()+1);
    for(char c:hex)require((c>='0'&&c<='9')||(c>='A'&&c<='F'),"Invalid virtual hex");
    return QByteArray::fromHex(hex);
}
QList<QByteArray> batch(const QByteArray& response,unsigned seq,unsigned count){
    const auto tokens=response.split(' ');
    require(tokens.size()==4+static_cast<int>(count)&&tokens[0]=="OK"&&tokens[1]=="FRAME"&&
            tokens[2]==QByteArray::number(seq)&&tokens[3]==QByteArray::number(count),"Unexpected virtual batch sequence or size");
    return tokens.mid(4);
}
void help(){
    std::cout<<"CamaroDiagVciProbe --host <private IPv4> --port <1..65535> --bits <11|29> --rate <250000|500000> --isolated\n"
             <<"Checks CDVCI/1 using synthetic RPM and VIN only. No physical adapter, discovery or retry.\n";
}
}
int main(int argc,char** argv){
    QCoreApplication app(argc,argv);
    const auto args=app.arguments();
    if(args.size()==2&&args[1]=="--help"){help();return 0;}
    try{
        require(args.size()==10&&args[1]=="--host"&&args[3]=="--port"&&args[5]=="--bits"&&args[7]=="--rate"&&args[9]=="--isolated","Use the documented explicit arguments");
        const QHostAddress address(args[2]);
        require(privateAddress(address)&&address.toString()==args[2],"Canonical private IPv4 required");
        bool valid=false;
        const auto port=args[4].toUInt(&valid);
        require(valid&&port>0&&port<=65535,"Invalid TCP port");
        require(args[6]=="11"||args[6]=="29","Expected 11 or 29 bit CAN");
        require(args[8]=="250000"||args[8]=="500000","Expected 250000 or 500000");
        const bool ext=args[6]=="29";
        const QByteArray dest=ext?"T18DB33F1":"t7DF",source=ext?"T18DAF110":"t7E8";
        const QByteArray flow=ext?"T18DA10F1":"t7E0";
        Rpc rpc(address,static_cast<quint16>(port));
        rpc.expect("HELLO","OK CDVCI/1 SYNTHETIC CAN");
        rpc.expect("CAPS","OK CLASSIC_CAN ISO_TP_READ FRAME_BATCH NO_HARDWARE");
        rpc.expect("STATUS","OK CLOSED SEQUENCE=0");
        rpc.expect("OPEN "+args[6].toLatin1()+" "+args[8].toLatin1(),"OK");
        const auto rpm=ecmPdu(batch(rpc.exchange("FRAME "+dest+"302010C"),1,1).first(),source);
        require(rpm.size()==5&&rpm[0]==4&&rpm[1]==0x41&&rpm[2]==0x0c,"Invalid synthetic RPM reply");
        const auto first=ecmPdu(batch(rpc.exchange("FRAME "+dest+"3020902"),2,1).first(),source);
        require(first.size()==8&&first[0]==0x10&&first[1]==20,"Invalid synthetic VIN first frame");
        auto vin=first.mid(2);
        const auto remaining=batch(rpc.exchange("FRAME "+flow+"3030000"),3,2);
        for(int i=0;i<remaining.size();++i){
            const auto part=ecmPdu(remaining[i],source);
            require(part.size()==8&&part[0]==0x21+i,"Invalid synthetic consecutive frame");
            vin+=part.mid(1);
        }
        require(vin.size()==20&&vin[0]==0x49&&vin[1]==2&&vin[2]==1,"Invalid synthetic VIN PDU");
        rpc.expect("CLOSE","OK");
        rpc.expect("STATUS","OK CLOSED SEQUENCE=3");
        std::cout<<"PASS SYNTHETIC ONLY: RPM PDU "<<rpm.mid(1).toHex().toUpper().constData()
                 <<"; VIN PDU "<<vin.toHex().toUpper().constData()<<'\n';
        return 0;
    }catch(const std::exception& e){std::cerr<<"Virtual VCI refused: "<<e.what()<<'\n';help();return 1;}
}
