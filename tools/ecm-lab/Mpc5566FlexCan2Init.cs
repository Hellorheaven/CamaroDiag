using System;
using Antmicro.Renode.Peripherals.Bus;

// Independent implementation of the MPC5566 FlexCAN2 configuration subset.
// NXP MPC5566RM rev 2, ch.22, pp.22-6, 22-10..13, 22-17..18.
// Internal loopback subset only. No external CAN, IRQ routing or real clock.
namespace Antmicro.Renode.Peripherals.CAN
{
    public sealed class Mpc5566FlexCan2Init : IDoubleWordPeripheral, IKnownSize
    {
        private const uint Mdis=0x80000000, Frz=0x40000000, Halt=0x10000000,
            NotReady=0x08000000, SoftReset=0x02000000, FreezeAck=0x01000000,
            ReservedOne=0x00800000, WarningEnable=0x00200000, DisableAck=0x00100000,
            SelfReceptionDisable=0x00020000, IndividualMaskEnable=0x00010000,
            MaxMb=0x3f, IdMask=0x1fffffff;
        private const uint Writable=Mdis|Frz|Halt|WarningEnable|SelfReceptionDisable|IndividualMaskEnable|MaxMb;
        private readonly uint[] mailbox=new uint[256];
        private readonly bool[] mailboxKnown=new bool[256];
        private readonly uint[] individualMask=new uint[64];
        private readonly bool[] individualKnown=new bool[64];
        private uint configuration,control,globalMask,mask14,mask15,interruptMaskHigh,interruptMaskLow;
        private uint timer,flagsHigh,flagsLow;
        private int lockedBuffer=-1;
        private readonly bool[] unread=new bool[64];
        private const uint Loopback=0x1000, ListenOnly=8, CodeMask=0x0f000000, Ide=0x00200000, Srr=0x00400000, Rtr=0x00100000;
        private bool RunningLoopback { get { return !Disabled&&!Frozen&&(control&Loopback)!=0; } }

        public Mpc5566FlexCan2Init(){Reset();}
        public long Size { get { return 0x4000; } }
        private bool Disabled { get { return (configuration&Mdis)!=0; } }
        private bool Frozen { get { return !Disabled&&(configuration&(Frz|Halt))==(Frz|Halt); } }
        private uint Status {
            get {
                return configuration|ReservedOne|(Disabled?DisableAck|NotReady:Frozen?FreezeAck|NotReady:0u);
            }
        }
        // Hard reset establishes only defined reset registers. Undefined RAM is
        // deliberately unreadable until initialized; no assumption of zeros.
        public void Reset()
        {
            control=0;globalMask=mask14=mask15=IdMask;
            Array.Clear(mailboxKnown,0,mailboxKnown.Length);
            Array.Clear(individualKnown,0,individualKnown.Length);
            ResetLogic(false);
        }
        private void ResetLogic(bool preserveDisabled)
        {
            uint disabled=preserveDisabled?configuration&Mdis:0;
            configuration=disabled|Frz|Halt|15;
            interruptMaskHigh=interruptMaskLow=timer=flagsHigh=flagsLow=0;
            lockedBuffer=-1;
            Array.Clear(unread,0,unread.Length);
        }
        private static bool MailboxOffset(long offset){return offset>=0x80&&offset<0x480&&(offset&3)==0;}
        private static bool MaskOffset(long offset){return offset>=0x880&&offset<0x980&&(offset&3)==0;}
        private static Exception Unsupported(long offset)
        {
            return new NotSupportedException("MPC5566 FlexCAN2 laboratory subset: unsupported access at 0x"+offset.ToString("X"));
        }
        private void RequireFreeze(long offset)
        {
            if(!Frozen)throw Unsupported(offset);
        }
        private void WriteConfiguration(uint value)
        {
            // Instantaneous handshake is a model approximation. Permit only
            // explicit internal loopback, never external bus normal mode.
            uint next=value&Writable;
            if((value&SoftReset)!=0){
                configuration=(configuration&~Mdis)|(next&Mdis);
                ResetLogic(true);
                return;
            }
            bool run=(next&Mdis)==0&&(next&(Frz|Halt))!=(Frz|Halt);
            if(run&&((control&Loopback)==0||(control&ListenOnly)!=0))
                throw new NotSupportedException("MPC5566 FlexCAN2 external normal/listen-only mode not implemented");
            if(run&&!RunningLoopback){
                // Simultaneous pending TX arbitration is not modeled. Require
                // software to arm TX after leaving freeze for this experiment.
                for(int i=0;i<=(int)(next&MaxMb);i++){
                    if(!mailboxKnown[4*i])throw new InvalidOperationException("Initialize active mailbox CS before loopback");
                    if(Code(mailbox[4*i])!=0&&Code(mailbox[4*i])!=4&&Code(mailbox[4*i])!=8)
                        throw new NotSupportedException("Unsupported initial mailbox code");
                }
            }
            if(!Frozen&&(next&MaxMb)!=(configuration&MaxMb))
                throw new InvalidOperationException("MAXMB requires freeze mode");
            configuration=next;
            if(!RunningLoopback)lockedBuffer=-1;
        }
        private static uint Code(uint cs){return (cs>>24)&15;}
        private void SetFlag(int index)
        {
            if(index<32)flagsLow|=1u<<index;
            else flagsHigh|=1u<<(index-32);
        }
        // Expose pending mask state to the monitor, not a CPU IRQ line.
        public uint PendingLow(){return flagsLow&interruptMaskLow;}
        public uint PendingHigh(){return flagsHigh&interruptMaskHigh;}
        private void Unlock()
        {
            if(lockedBuffer>=0){unread[lockedBuffer]=false;lockedBuffer=-1;}
        }
        private uint MatchMask(int index)
        {
            if((configuration&IndividualMaskEnable)==0)
                return index==14?mask14:index==15?mask15:globalMask;
            if(!individualKnown[index])throw new InvalidOperationException("Initialize RX mask");
            return individualMask[index];
        }
        private void TransmitLoopback(int index,uint cs)
        {
            int p=index*4;
            int length=(int)((cs>>16)&15);
            bool ext=(cs&Ide)!=0;
            if(length>8||(cs&Rtr)!=0||(ext&&(cs&Srr)==0))
                throw new NotSupportedException("Only classic data frames with DLC 0..8");
            if(!mailboxKnown[p]||Code(mailbox[p])!=8||!mailboxKnown[p+1]||
                (length>0&&!mailboxKnown[p+2])||(length>4&&!mailboxKnown[p+3]))
                throw new InvalidOperationException("Incomplete inactive TX mailbox");
            uint id=mailbox[p+1]&(ext?IdMask:0x1ffc0000u);
            int receiver=-1;
            if((configuration&SelfReceptionDisable)==0){
                for(int i=0;i<=(int)(configuration&MaxMb);i++){
                    if(i==index||i==lockedBuffer)continue;
                    int r=i*4;
                    if(!mailboxKnown[r])throw new InvalidOperationException("Uninitialized active CS");
                    uint rc=Code(mailbox[r]);
                    if(rc!=4&&rc!=2&&rc!=6)continue;
                    if(!mailboxKnown[r+1])throw new InvalidOperationException("Uninitialized RX ID");
                    if(((mailbox[r]&Ide)!=0)!=ext)continue;
                    uint mask=MatchMask(i)&(ext?IdMask:0x1ffc0000u);
                    if(((mailbox[r+1]^id)&mask)!=0)continue;
                    // In individual-mask mode, reception queue arbitration
                    // is not implemented. Refuse multiple eligible matches.
                    if(receiver>=0&&(configuration&IndividualMaskEnable)!=0)
                        throw new NotSupportedException("Multiple matching RX mailboxes in queue mode");
                    if(receiver<0)receiver=i;
                }
            }
            // Deterministic frame-event counter, NOT real CAN bit timing.
            timer=(timer+1)&0xffff;
            mailbox[p]=(cs&~(CodeMask|0xffffu))|0x08000000|timer;
            SetFlag(index);
            if(receiver<0)return;
            int dst=receiver*4;
            uint rxCode=unread[receiver]?6u:2u;
            mailbox[dst]=(cs&(Ide|Srr|0x000f0000u))|(rxCode<<24)|timer;
            mailbox[dst+1]=id;
            for(int word=0;word<2;word++){
                uint value=0;
                for(int b=0;b<4;b++){
                    int byteIndex=word*4+b;
                    if(byteIndex<length)value|=mailbox[p+2+word]&(0xff000000u>>(8*b));
                }
                mailbox[dst+2+word]=value;
            }
            for(int w=0;w<4;w++)mailboxKnown[dst+w]=true;
            unread[receiver]=true;
            SetFlag(receiver);
        }
        public uint ReadDoubleWord(long offset)
        {
            if(offset==0)return Status;
            if(offset==4)return control;
            if(offset==0x10)return globalMask;
            if(offset==0x14)return mask14;
            if(offset==0x18)return mask15;
            if(offset==0x24)return interruptMaskHigh;
            if(offset==0x28)return interruptMaskLow;
            if(offset==0x2c)return flagsHigh;
            if(offset==0x30)return flagsLow;
            if(!RunningLoopback)RequireFreeze(offset);
            if(offset==8){Unlock();return timer;}
            if(MailboxOffset(offset)){
                int i=(int)((offset-0x80)/4);
                if(!mailboxKnown[i])throw new InvalidOperationException("Undefined FlexCAN mailbox word");
                if(RunningLoopback){
                    if(i/4>(int)(configuration&MaxMb))throw Unsupported(offset);
                    if(i%4==0){
                        // Rereading the same CS is not an unlock event.
                        if(lockedBuffer!=i/4)Unlock();
                        uint code=Code(mailbox[i]);
                        if(code==2||code==4||code==6)lockedBuffer=i/4;
                    }
                }
                return mailbox[i];
            }
            if(MaskOffset(offset)){
                if((configuration&IndividualMaskEnable)==0)throw Unsupported(offset);
                int i=(int)((offset-0x880)/4);
                if(!individualKnown[i])throw new InvalidOperationException("Undefined FlexCAN individual mask");
                return individualMask[i];
            }
            throw Unsupported(offset);
        }
        public void WriteDoubleWord(long offset,uint value)
        {
            if(offset==0){WriteConfiguration(value);return;}
            if(offset==0x24){interruptMaskHigh=value;return;}
            if(offset==0x28){interruptMaskLow=value;return;}
            if(offset==0x2c){flagsHigh&=~value;return;}
            if(offset==0x30){flagsLow&=~value;return;}
            if(RunningLoopback&&MailboxOffset(offset)){
                int i=(int)((offset-0x80)/4), index=i/4;
                if(index>(int)(configuration&MaxMb)||index==lockedBuffer)throw Unsupported(offset);
                if(i%4==0){
                    uint code=Code(value);
                    if(code==12){TransmitLoopback(index,value);return;}
                    if(code!=0&&code!=4&&code!=8)throw Unsupported(offset);
                    unread[index]=false;
                }else if(!mailboxKnown[index*4]||(Code(mailbox[index*4])!=0&&Code(mailbox[index*4])!=8))throw Unsupported(offset);
                mailbox[i]=value;mailboxKnown[i]=true;return;
            }
            RequireFreeze(offset);
            switch(offset){
                case 4: control=value&0xfffffcff;return;
                case 8: timer=value&0xffff;return;
                case 0x10:globalMask=value&IdMask;return;
                case 0x14:mask14=value&IdMask;return;
                case 0x18:mask15=value&IdMask;return;
            }
            if(MailboxOffset(offset)){
                int i=(int)((offset-0x80)/4);
                mailbox[i]=value;mailboxKnown[i]=true;return;
            }
            if(MaskOffset(offset)){
                if((configuration&IndividualMaskEnable)==0)throw Unsupported(offset);
                int i=(int)((offset-0x880)/4);
                individualMask[i]=value&IdMask;individualKnown[i]=true;return;
            }
            throw Unsupported(offset);
        }

        // Independent monitor recipe; neither this nor the frame-event timer
        // represents execution of a production ECU.
        public bool LoopbackSelfTest()
        {
            var p=new Mpc5566FlexCan2Init();
            p.WriteDoubleWord(0,Frz|Halt|63);
            for(int i=0;i<64;i++)p.WriteDoubleWord(0x80+i*16,0);
            p.WriteDoubleWord(4,Loopback);
            p.WriteDoubleWord(0x84,0x123u<<18);
            p.WriteDoubleWord(0x80,0x04000000);
            p.WriteDoubleWord(0x470,0x08000000);
            p.WriteDoubleWord(0x474,0x123u<<18);
            p.WriteDoubleWord(0x478,0x11223344);
            p.WriteDoubleWord(0x47c,0x55667788);
            p.WriteDoubleWord(0x24,0x80000000);
            p.WriteDoubleWord(0x28,1);
            p.WriteDoubleWord(0,Frz|63);
            p.WriteDoubleWord(0x470,0x0c080000);
            if(p.PendingHigh()!=0x80000000||p.PendingLow()!=1||
                Code(p.ReadDoubleWord(0x470))!=8||Code(p.ReadDoubleWord(0x80))!=2||
                p.ReadDoubleWord(0x88)!=0x11223344||p.ReadDoubleWord(0x8c)!=0x55667788)return false;
            p.WriteDoubleWord(0x30,1);
            // Locked RX buffer cannot be overwritten.
            p.WriteDoubleWord(0x470,0x0c080000);
            if(p.PendingLow()!=0||Code(p.ReadDoubleWord(0x80))!=2||p.ReadDoubleWord(8)!=2)return false;
            p.WriteDoubleWord(0x470,0x0c080000);
            p.WriteDoubleWord(0x470,0x0c080000);
            if(Code(p.ReadDoubleWord(0x80))!=6)return false;
            p.ReadDoubleWord(8);
            p.WriteDoubleWord(0x2c,0x80000000);p.WriteDoubleWord(0x30,1);
            if(p.PendingHigh()!=0||p.PendingLow()!=0)return false;
            p.WriteDoubleWord(0,Frz|63|SelfReceptionDisable);
            p.WriteDoubleWord(0x470,0x0c080000);
            return p.PendingHigh()==0x80000000&&p.PendingLow()==0;
        }

        public bool ExtendedLoopbackSelfTest()
        {
            var p=new Mpc5566FlexCan2Init();
            p.WriteDoubleWord(0,Frz|Halt|1|IndividualMaskEnable);
            p.WriteDoubleWord(4,Loopback);
            p.WriteDoubleWord(0x80,0x04000000|Ide);
            p.WriteDoubleWord(0x84,0x18daf110);
            p.WriteDoubleWord(0x880,0x1ffffff0);
            p.WriteDoubleWord(0x90,0x08000000);
            p.WriteDoubleWord(0x94,0x18daf112);
            p.WriteDoubleWord(0x98,0xabcd0000);
            p.WriteDoubleWord(0,Frz|1|IndividualMaskEnable);
            p.WriteDoubleWord(0x90,0x0c020000|Ide|Srr);
            if(p.ReadDoubleWord(0x30)!=3||Code(p.ReadDoubleWord(0x80))!=2||
                p.ReadDoubleWord(0x84)!=0x18daf112||p.ReadDoubleWord(0x88)!=0xabcd0000||
                p.ReadDoubleWord(0x8c)!=0)return false;
            p.ReadDoubleWord(8);p.WriteDoubleWord(0x30,3);
            p.WriteDoubleWord(0x94,0x18daf120);
            p.WriteDoubleWord(0x90,0x0c020000|Ide|Srr);
            if(p.ReadDoubleWord(0x30)!=2)return false;
            try{p.WriteDoubleWord(0x90,0x0c020000|Ide|Srr|Rtr);return false;}
            catch(NotSupportedException){}
            return p.ReadDoubleWord(0x30)==2;
        }

        // Monitor-invoked synthetic model assertions, no original firmware.
        // This method uses a fresh instance, not the loaded machine state.
        public bool ConfigurationSelfTest()
        {
            var p=new Mpc5566FlexCan2Init();
            if(p.ReadDoubleWord(0)!=0x5980000f||p.ReadDoubleWord(0x10)!=IdMask)return false;
            p.WriteDoubleWord(0,Frz|Halt|IndividualMaskEnable|63);
            p.WriteDoubleWord(0x47c,0x01020304);
            p.WriteDoubleWord(0x97c,0xffffffff);
            p.WriteDoubleWord(4,0x12345678);
            p.WriteDoubleWord(0x10,0x12345678);
            p.WriteDoubleWord(0x28,0xffffffff);
            p.WriteDoubleWord(8,0x12345678);
            if(p.ReadDoubleWord(0x47c)!=0x01020304||p.ReadDoubleWord(0x97c)!=IdMask||
               p.ReadDoubleWord(8)!=0x5678)return false;
            p.WriteDoubleWord(0,SoftReset);
            if(p.ReadDoubleWord(0)!=0x5980000f||p.ReadDoubleWord(4)!=(0x12345678&0xfffffcff)||
               p.ReadDoubleWord(0x10)!=0x12345678||p.ReadDoubleWord(0x28)!=0||
               p.ReadDoubleWord(8)!=0||p.ReadDoubleWord(0x47c)!=0x01020304)return false;
            p.WriteDoubleWord(0,Mdis|Frz|Halt|15);
            if((p.ReadDoubleWord(0)&(FreezeAck|DisableAck|NotReady))!=(DisableAck|NotReady))return false;
            p.WriteDoubleWord(0,Frz|Halt|15);
            try{p.WriteDoubleWord(0,Frz|15);return false;}
            catch(NotSupportedException){}
            return p.ReadDoubleWord(0)==0x5980000f;
        }
    }
}
