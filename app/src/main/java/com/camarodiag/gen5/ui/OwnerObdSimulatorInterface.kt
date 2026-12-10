package com.camarodiag.gen5.ui

/** Client API, network transport and simulated vehicle bus are separate.
 * Names describe independent research targets, never vendor authentication.
 */
internal enum class OwnerSimInterface(val label:String,val implemented:Boolean=false){
    ELM327("ELM327",true),
    STN("STN / OBDLink — subset",true),
    VCI("VCI — CDVCI/1 virtual CAN",true),
    J2534("J2534 — CDPT/1 virtual ISO15765",true),
    D_PDU("MVCI / D-PDU API (ISO 22900-2)"),
    RP1210("TMC RP1210"),
    SOCKETCAN("SocketCAN / vCAN"),
    SLCAN("SLCAN / LAWICEL — virtual subset",true),
    PCAN("PEAK PCAN"),
    KVASER("Kvaser CANlib"),
    VECTOR("Vector XL API"),
    GS_USB("gs_usb / CANable"),
    KKL("KKL / serial K-Line"),
    DOIP("Native DoIP (ISO 13400)"),
    GM_MDI("GM MDI / MDI 2"),
    GM_TECH2("GM Tech 2"),
    VAG_VAS("VAG VAS 6154 / 5054A"),
    BMW_ICOM("BMW ICOM"),
    BMW_ENET("BMW ENET"),
    BMW_KDCAN("BMW K+DCAN"),
    FORD_VCM("Ford VCM"),
    PSA_ACTIA("PSA XS Evolution / Lexia"),
    RENAULT_CLIP("Renault CAN Clip"),
    JLR_VCI("JLR VCI"),
    TOYOTA_VIM("Toyota VIM"),
    HONDA_HIM("Honda HIM / MVCI"),
    NISSAN_CONSULT("Nissan CONSULT VI"),
    MITSUBISHI_MUT("Mitsubishi MUT-III VCI"),
    MERCEDES_SDX("Mercedes-Benz SDconnect / XENTRY VCI"),
    CAMARODIAG("CamaroDiag Connecteur"),
    CUSTOM("Custom / documented VCI");

    fun permits(mode:OwnerSimTransportMode,bus:OwnerSimBus)=implemented&&
        mode in OwnerSimTransportMode.entries&&bus.implemented&&
        (this !in setOf(J2534,SLCAN,VCI)||bus==OwnerSimBus.AUTO||bus.elmProtocol?.let{it in 6..9}==true)
}
internal enum class OwnerSimBus(val elmProtocol:Int?,val implemented:Boolean,val label:String){
    AUTO(null,true,"AUTO (ELM 1–9)"),
    J1850_PWM(1,true,"SAE J1850 PWM"),
    J1850_VPW(2,true,"SAE J1850 VPW"),
    KLINE_ISO9141(3,true,"K-Line — ISO 9141-2"),
    KLINE_KWP_SLOW(4,true,"K-Line — ISO 14230-4 Slow Init"),
    KLINE_KWP_FAST(5,true,"K-Line — ISO 14230-4 Fast Init"),
    CAN11_500(6,true,"CAN 11-bit / 500 kbit/s"),
    CAN29_500(7,true,"CAN 29-bit / 500 kbit/s"),
    CAN11_250(8,true,"CAN 11-bit / 250 kbit/s"),
    CAN29_250(9,true,"CAN 29-bit / 250 kbit/s"),
    SW_CAN(null,false,"SW-CAN / SAE J2411"),
    MS_CAN(null,false,"MS-CAN"),
    LS_CAN(null,false,"Low-speed / fault-tolerant CAN"),
    CAN_FD(null,false,"CAN FD"),
    LIN(null,false,"LIN / ISO 17987"),
    ALDL(null,false,"GM ALDL / UART"),
    J1708(null,false,"SAE J1708 / J1587"),
    DOIP(null,false,"Ethernet / DoIP"),
    SCI(null,false,"SAE J2610 / SCI"),
    FLEXRAY(null,false,"FlexRay"),
    MOST(null,false,"MOST");
    val initialProtocol get()=elmProtocol?:6
    fun accepts(number:Int)=implemented&&number in 1..9&&(elmProtocol==null||elmProtocol==number)
}
