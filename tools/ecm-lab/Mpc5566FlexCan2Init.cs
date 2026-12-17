using System;
using System.Collections.Generic;
using Antmicro.Renode.Core;
using Antmicro.Renode.Peripherals.Bus;

// Independent implementation of the MPC5566 FlexCAN2 configuration subset.
// NXP MPC5566RM rev 2, ch.22, pp.22-6, 22-10..13, 22-17..18.
// Internal loopback and explicit two-node laboratory bus; no host CAN or real clock.
namespace Antmicro.Renode.Peripherals.CAN
{
    public sealed class Mpc5566FlexCan2Init : IDoubleWordPeripheral, IKnownSize, INumberedGPIOOutput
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
        private Frame deferredReceive;
        private uint deferredTimestamp;
        private uint deferredReplacements;
        private readonly bool[] unread=new bool[64];
        private const uint Loopback=0x1000, ListenOnly=8, CodeMask=0x0f000000, Ide=0x00200000, Srr=0x00400000, Rtr=0x00100000;
        private bool Running { get { return !Disabled&&!Frozen; } }
        private bool RunningLoopback { get { return Running&&(control&Loopback)!=0; } }
        private bool RunningPeer { get { return Running&&(control&Loopback)==0&&peer!=null; } }
        private Mpc5566FlexCan2Init peer;
        private int pendingTx=-1;
        private uint attemptsWithoutAck;
        // Only a paused, single-machine experiment. The link is a direct
        // in-process pair, not Renode CANHub, SocketCAN or a host connection.
        public void ConnectLaboratoryPeer(Mpc5566FlexCan2Init other)
        {
            if(other==null||ReferenceEquals(this,other)||!Frozen||!other.Frozen||
                peer!=null||other.peer!=null)
                throw new InvalidOperationException("Connect two distinct frozen unconnected lab controllers");
            peer=other;other.peer=this;
        }
        public uint AttemptsWithoutAck(){return attemptsWithoutAck;}
        public bool HasPendingTransmission(){return pendingTx>=0;}

        private readonly Dictionary<int,IGPIO> connections=new Dictionary<int,IGPIO>();
        public IReadOnlyDictionary<int,IGPIO> Connections { get { return connections; } }
        public Mpc5566FlexCan2Init()
        {
            for(int i=0;i<18;i++)connections.Add(i,new GPIO());
            Reset();
        }
        private void UpdateIrqs()
        {
            uint low=PendingLow(),high=PendingHigh();
            for(int i=0;i<16;i++)connections[i].Set((low&(1u<<i))!=0);
            connections[16].Set((low&0xffff0000u)!=0);
            connections[17].Set(high!=0);
        }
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
            lockedBuffer=-1;pendingTx=-1;attemptsWithoutAck=0;
            deferredReceive=null;deferredTimestamp=deferredReplacements=0;
            Array.Clear(unread,0,unread.Length);
            UpdateIrqs();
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
            // Instantaneous handshake is a model approximation. Normal mode
            // requires an explicitly paired in-process laboratory peer.
            uint next=value&Writable;
            if((value&SoftReset)!=0){
                configuration=(configuration&~Mdis)|(next&Mdis);
                ResetLogic(true);
                return;
            }
            bool run=(next&Mdis)==0&&(next&(Frz|Halt))!=(Frz|Halt);
            if(run&&((control&ListenOnly)!=0||((control&Loopback)==0&&peer==null)))
                throw new NotSupportedException("MPC5566 FlexCAN2 requires loopback or explicit peer; listen-only unsupported");
            if(!run&&pendingTx>=0)
                throw new InvalidOperationException("Deactivate pending TX before freeze/disable");
            if(run&&!Running){
                // Require software to arm TX after leaving freeze for this experiment.
                for(int i=0;i<=(int)(next&MaxMb);i++){
                    if(!mailboxKnown[4*i])throw new InvalidOperationException("Initialize active mailbox CS before loopback");
                    if(Code(mailbox[4*i])!=0&&Code(mailbox[4*i])!=4&&Code(mailbox[4*i])!=8)
                        throw new NotSupportedException("Unsupported initial mailbox code");
                }
            }
            if(!Frozen&&(next&MaxMb)!=(configuration&MaxMb))
                throw new InvalidOperationException("MAXMB requires freeze mode");
            configuration=next;
            if(!Running)Unlock();
        }
        private static uint Code(uint cs){return (cs>>24)&15;}
        private void SetFlag(int index)
        {
            if(index<32)flagsLow|=1u<<index;
            else flagsHigh|=1u<<(index-32);
            UpdateIrqs();
        }
        // Same pending mask state drives GPIOs and monitor observations.
        public uint PendingLow(){return flagsLow&interruptMaskLow;}
        public uint PendingHigh(){return flagsHigh&interruptMaskHigh;}
        // The CPU's CS read and subsequent unlock consume the old MB.
        // Move the latest matching frame from the internal SMB only now;
        // keep its arrival timestamp, rather than the time of CPU access.
        private void Unlock()
        {
            if(lockedBuffer<0)return;
            int index=lockedBuffer;
            lockedBuffer=-1;
            unread[index]=false;
            Frame pending=deferredReceive;
            uint timestamp=deferredTimestamp;
            deferredReceive=null;
            deferredTimestamp=0;
            if(pending!=null)StoreReceived(pending,index,timestamp);
        }
        private void DeactivateLockedBuffer(int index)
        {
            if(index!=lockedBuffer)return;
            // A CS write deactivates the locked MB; no transfer from SMB.
            lockedBuffer=-1;
            unread[index]=false;
            deferredReceive=null;
            deferredTimestamp=0;
        }
        public bool HasDeferredReceive(){return deferredReceive!=null;}
        public uint DeferredReplacements(){return deferredReplacements;}
        private uint MatchMask(int index)
        {
            if((configuration&IndividualMaskEnable)==0)
                return index==14?mask14:index==15?mask15:globalMask;
            if(!individualKnown[index])throw new InvalidOperationException("Initialize RX mask");
            return individualMask[index];
        }
        private sealed class Frame
        {
            public readonly uint Cs,Id,Word0,Word1;
            public Frame(uint cs,uint id,uint word0,uint word1)
            {Cs=cs;Id=id;Word0=word0;Word1=word1;}
        }
        private Frame MakeFrame(int index,uint cs,uint requiredCode)
        {
            int p=index*4,length=(int)((cs>>16)&15);
            bool ext=(cs&Ide)!=0;
            if(length>8||(cs&Rtr)!=0||(ext&&(cs&Srr)==0))
                throw new NotSupportedException("Only classic data frames with DLC 0..8");
            if(!mailboxKnown[p]||Code(mailbox[p])!=requiredCode||!mailboxKnown[p+1]||
                (length>0&&!mailboxKnown[p+2])||(length>4&&!mailboxKnown[p+3]))
                throw new InvalidOperationException("Incomplete TX mailbox");
            uint word0=0,word1=0;
            for(int i=0;i<length;i++){
                uint mask=0xff000000u>>(8*(i%4));
                if(i<4)word0|=mailbox[p+2]&mask;
                else word1|=mailbox[p+3]&mask;
            }
            return new Frame(cs,mailbox[p+1]&(ext?IdMask:0x1ffc0000u),word0,word1);
        }
        // No changes to either node during matching. ACK eligibility is
        // independent of acceptance by a specific RX buffer.
        private int FindReceiver(Frame frame,int excluded)
        {
            bool ext=(frame.Cs&Ide)!=0;
            int firstFree=-1,lastMatch=-1;
            bool queue=(configuration&IndividualMaskEnable)!=0;
            for(int i=0;i<=(int)(configuration&MaxMb);i++){
                if(i==excluded)continue;
                int r=i*4;
                if(!mailboxKnown[r])throw new InvalidOperationException("Uninitialized active CS");
                uint rc=Code(mailbox[r]);
                if(rc!=4&&rc!=2&&rc!=6)continue;
                if(!mailboxKnown[r+1])throw new InvalidOperationException("Uninitialized RX ID");
                if(((mailbox[r]&Ide)!=0)!=ext)continue;
                uint mask=MatchMask(i)&(ext?IdMask:0x1ffc0000u);
                if(((mailbox[r+1]^frame.Id)&mask)!=0)continue;
                if(!queue)return i;
                if(firstFree<0&&!unread[i]&&i!=lockedBuffer)firstFree=i;
                lastMatch=i;
            }
            return firstFree>=0?firstFree:lastMatch;
        }
        private void StoreReceived(Frame frame,int receiver,uint timestamp)
        {
            if(receiver<0)return;
            if(receiver==lockedBuffer){
                if(deferredReceive!=null&&deferredReplacements<uint.MaxValue)deferredReplacements++;
                deferredReceive=frame;
                deferredTimestamp=timestamp;
                return;
            }
            int dst=receiver*4;
            uint rxCode=unread[receiver]?6u:2u;
            mailbox[dst]=(frame.Cs&(Ide|Srr|0x000f0000u))|(rxCode<<24)|(timestamp&0xffff);
            mailbox[dst+1]=frame.Id;
            mailbox[dst+2]=frame.Word0;mailbox[dst+3]=frame.Word1;
            for(int w=0;w<4;w++)mailboxKnown[dst+w]=true;
            unread[receiver]=true;
            SetFlag(receiver);
        }
        private void CompleteTransmission(int index,Frame frame,int selfReceiver)
        {
            timer=(timer+1)&0xffff;
            mailbox[index*4]=(frame.Cs&~(CodeMask|0xffffu))|0x08000000|timer;
            SetFlag(index);
            StoreReceived(frame,selfReceiver,timer);
        }
        private void TransmitLoopback(int index,uint cs)
        {
            Frame frame=MakeFrame(index,cs,8);
            int receiver=(configuration&SelfReceptionDisable)==0?FindReceiver(frame,index):-1;
            CompleteTransmission(index,frame,receiver);
        }
        private void ArmPeerTransmission(int index,uint cs)
        {
            if(pendingTx>=0)throw new NotSupportedException("Only one pending TX per laboratory node");
            MakeFrame(index,cs,8);
            mailbox[index*4]=cs;pendingTx=index;
        }
        // Compare classic data frame arbitration fields, not payload or
        // mailbox number. Bosch CAN 2.0 part B, pp.43-45: lower base ID
        // dominates; at equal base a standard data frame wins over SRR.
        private static int CompareArbitration(Frame a,Frame b)
        {
            int order=(a.Id>>18).CompareTo(b.Id>>18);
            if(order!=0)return order;
            bool extendedA=(a.Cs&Ide)!=0,extendedB=(b.Cs&Ide)!=0;
            if(extendedA!=extendedB)return extendedA?1:-1;
            return a.Id.CompareTo(b.Id);
        }
        // Explicit monitor step only while the emulation is paused. No
        // background retries, bus clock or error confinement.
        // On an absent/incompatible peer, leave TX armed and IFLAG unchanged.
        public string StepLaboratoryBus()
        {
            if(!RunningPeer||pendingTx<0)return "NO_PENDING_TX";
            if(!peer.RunningPeer||!ReferenceEquals(peer.peer,this)||
                (control&0xffff0007u)!=(peer.control&0xffff0007u)){
                if(attemptsWithoutAck<uint.MaxValue)attemptsWithoutAck++;
                return "NO_ACK_MODEL_PENDING";
            }
            int index=pendingTx;
            Frame frame=MakeFrame(index,mailbox[index*4],12);
            if(peer.pendingTx>=0){
                Frame other=peer.MakeFrame(peer.pendingTx,peer.mailbox[peer.pendingTx*4],12);
                int order=CompareArbitration(frame,other);
                // Equal arbitration fields may lead to identical transmission
                // without a third-node ACK, or a later bit error. Neither is
                // modeled: preserve both mailboxes and all completion flags.
                if(order==0)return "EQUAL_ARBITRATION_UNSUPPORTED";
                if(order>0)return "PEER_WON_"+peer.DeliverPendingFrame(other);
            }
            return DeliverPendingFrame(frame);
        }
        // Bounded, explicit progression for a paused two-node experiment.
        // May be invoked from either end. Stops on the first non-progress
        // result; it never spins on a missing ACK or equal arbitration.
        public string AdvanceLaboratoryBus(int maxFrames)
        {
            if(maxFrames<1||maxFrames>2)throw new ArgumentOutOfRangeException(nameof(maxFrames));
            if(peer==null||!ReferenceEquals(peer.peer,this))return "NO_LAB_PAIR";
            int delivered=0;
            while(delivered<maxFrames){
                Mpc5566FlexCan2Init sender=pendingTx>=0?this:peer.pendingTx>=0?peer:null;
                if(sender==null)return "DRAINED:"+delivered;
                string result=sender.StepLaboratoryBus();
                if(!result.StartsWith("ACK_",StringComparison.Ordinal)&&
                    !result.StartsWith("PEER_WON_ACK_",StringComparison.Ordinal))
                    return "BLOCKED:"+delivered+":"+result;
                delivered++;
            }
            return (pendingTx<0&&peer.pendingTx<0?"DRAINED:":"LIMIT:")+delivered;
        }
        private string DeliverPendingFrame(Frame frame)
        {
            int index=pendingTx;
            int rx=peer.FindReceiver(frame,-1);
            int selfRx=(configuration&SelfReceptionDisable)==0?FindReceiver(frame,index):-1;
            // All validation before commit. Idealized peer ACK even if no
            // acceptance filter matches; no simulated electrical ACK timing.
            peer.timer=(peer.timer+1)&0xffff;
            bool deferred=rx>=0&&rx==peer.lockedBuffer;
            peer.StoreReceived(frame,rx,peer.timer);
            CompleteTransmission(index,frame,selfRx);
            pendingTx=-1;
            return deferred?"ACK_RX_DEFERRED":rx>=0?"ACK_AND_RX_BUFFER":"ACK_NO_RX_BUFFER";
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
            if(!Running)RequireFreeze(offset);
            if(offset==8){Unlock();return timer;}
            if(MailboxOffset(offset)){
                int i=(int)((offset-0x80)/4);
                if(!mailboxKnown[i])throw new InvalidOperationException("Undefined FlexCAN mailbox word");
                if(Running){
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
            if(offset==0x24){interruptMaskHigh=value;UpdateIrqs();return;}
            if(offset==0x28){interruptMaskLow=value;UpdateIrqs();return;}
            if(offset==0x2c){flagsHigh&=~value;UpdateIrqs();return;}
            if(offset==0x30){flagsLow&=~value;UpdateIrqs();return;}
            if(Running&&MailboxOffset(offset)){
                int i=(int)((offset-0x80)/4), index=i/4;
                if(index>(int)(configuration&MaxMb))throw Unsupported(offset);
                if(index==lockedBuffer&&i%4!=0)throw Unsupported(offset);
                if(i%4==0){
                    uint code=Code(value);
                    if(code==12){if(index==lockedBuffer)throw Unsupported(offset);if(RunningLoopback)TransmitLoopback(index,value);else ArmPeerTransmission(index,value);return;}
                    if(code!=0&&code!=4&&code!=8)throw Unsupported(offset);
                    if(index==pendingTx){
                        if(code!=8)throw new NotSupportedException("Cancel pending TX with inactive TX code");
                        pendingTx=-1;
                    }
                    DeactivateLockedBuffer(index);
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
            if(p.PendingLow()!=0||!p.HasDeferredReceive()||Code(p.ReadDoubleWord(0x80))!=2||p.ReadDoubleWord(8)!=2)return false;
            if(p.HasDeferredReceive()||p.PendingLow()!=1||(p.mailbox[0]&0xffff)!=2)return false;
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

        public bool DeferredReceiveSelfTest()
        {
            var p=new Mpc5566FlexCan2Init();
            p.WriteDoubleWord(0,Frz|Halt|1);
            p.WriteDoubleWord(4,Loopback);
            p.WriteDoubleWord(0x84,0x123u<<18);p.WriteDoubleWord(0x80,0x04000000);
            p.WriteDoubleWord(0x90,0x08000000);p.WriteDoubleWord(0x94,0x123u<<18);
            p.WriteDoubleWord(0x98,0x11000000);
            p.WriteDoubleWord(0x28,1);
            p.WriteDoubleWord(0,Frz|1);
            p.WriteDoubleWord(0x90,0x0c010000);
            if(Code(p.ReadDoubleWord(0x80))!=2||p.ReadDoubleWord(0x88)!=0x11000000)return false;
            p.WriteDoubleWord(0x30,3);
            p.WriteDoubleWord(0x98,0x22000000);p.WriteDoubleWord(0x90,0x0c010000);
            p.WriteDoubleWord(0x98,0x33000000);p.WriteDoubleWord(0x90,0x0c010000);
            if(!p.HasDeferredReceive()||p.DeferredReplacements()!=1||p.PendingLow()!=0||
                p.ReadDoubleWord(0x88)!=0x11000000)return false;
            // A nonmatching subsequent frame advances the model timer
            // but must not overwrite the deferred matching frame.
            p.WriteDoubleWord(0x94,0x456u<<18);p.WriteDoubleWord(0x90,0x0c010000);
            if(p.ReadDoubleWord(8)!=4||p.HasDeferredReceive()||p.PendingLow()!=1||
                p.ReadDoubleWord(0x88)!=0x33000000||(p.mailbox[0]&0xffff)!=3)return false;
            // Deactivation discards a deferred frame without raising RX.
            p.ReadDoubleWord(0x80);p.WriteDoubleWord(0x30,3);
            p.WriteDoubleWord(0x94,0x123u<<18);p.WriteDoubleWord(0x90,0x0c010000);
            if(!p.HasDeferredReceive())return false;
            p.WriteDoubleWord(0x80,0);
            p.ReadDoubleWord(8);
            return !p.HasDeferredReceive()&&p.PendingLow()==0&&Code(p.mailbox[0])==0;
        }

        public bool InterruptSelfTest()
        {
            var p=new Mpc5566FlexCan2Init();
            // Masked events remain recorded, and enabling a mask on a
            // pending event asserts the same level as a new event.
            p.SetFlag(0);p.SetFlag(15);p.SetFlag(16);p.SetFlag(31);p.SetFlag(32);p.SetFlag(63);
            for(int i=0;i<18;i++)if(p.connections[i].IsSet)return false;
            p.WriteDoubleWord(0x28,0x80018001);p.WriteDoubleWord(0x24,0x80000001);
            if(!p.connections[0].IsSet||!p.connections[15].IsSet||
                !p.connections[16].IsSet||!p.connections[17].IsSet)return false;
            p.WriteDoubleWord(0x30,0x00010001);p.WriteDoubleWord(0x2c,1);
            if(p.connections[0].IsSet||!p.connections[16].IsSet||!p.connections[17].IsSet)return false;
            p.WriteDoubleWord(0x28,0x00008000);p.WriteDoubleWord(0x24,0);
            if(!p.connections[15].IsSet||p.connections[16].IsSet||p.connections[17].IsSet)return false;
            if(p.ReadDoubleWord(0x30)!=0x80008000||p.ReadDoubleWord(0x2c)!=0x80000000)return false;
            p.WriteDoubleWord(0x28,0xffffffff);p.WriteDoubleWord(0x24,0xffffffff);
            if(!p.connections[16].IsSet||!p.connections[17].IsSet)return false;
            p.WriteDoubleWord(0,SoftReset);
            for(int i=0;i<18;i++)if(p.connections[i].IsSet)return false;
            return p.ReadDoubleWord(0x30)==0&&p.ReadDoubleWord(0x2c)==0;
        }

        public bool PeerBusSelfTest()
        {
            var a=new Mpc5566FlexCan2Init();var b=new Mpc5566FlexCan2Init();
            a.ConnectLaboratoryPeer(b);
            a.WriteDoubleWord(0,Frz|Halt|0|SelfReceptionDisable);
            b.WriteDoubleWord(0,Frz|Halt|0);
            a.WriteDoubleWord(0x80,0x08000000);a.WriteDoubleWord(0x84,0x123u<<18);
            a.WriteDoubleWord(0x88,0x11220000);
            b.WriteDoubleWord(0x80,0x04000000);b.WriteDoubleWord(0x84,0x123u<<18);
            a.WriteDoubleWord(0,Frz|SelfReceptionDisable);
            a.WriteDoubleWord(0x80,0x0c020000);
            if(a.StepLaboratoryBus()!="NO_ACK_MODEL_PENDING"||a.AttemptsWithoutAck()!=1||
                !a.HasPendingTransmission()||a.ReadDoubleWord(0x30)!=0||
                Code(a.ReadDoubleWord(0x80))!=12)return false;
            b.WriteDoubleWord(0,Frz);
            if(a.StepLaboratoryBus()!="ACK_AND_RX_BUFFER"||a.HasPendingTransmission()||
                a.ReadDoubleWord(0x30)!=1||b.ReadDoubleWord(0x30)!=1||
                Code(a.ReadDoubleWord(0x80))!=8||Code(b.ReadDoubleWord(0x80))!=2||
                b.ReadDoubleWord(0x88)!=0x11220000)return false;
            b.ReadDoubleWord(8);b.WriteDoubleWord(0x30,1);
            a.WriteDoubleWord(0x30,1);a.WriteDoubleWord(0x84,0x456u<<18);
            a.WriteDoubleWord(0x80,0x0c020000);
            if(a.StepLaboratoryBus()!="ACK_NO_RX_BUFFER"||a.ReadDoubleWord(0x30)!=1||b.ReadDoubleWord(0x30)!=0)return false;
            // Equal arbitration fields: no invented ACK or completion.
            b.WriteDoubleWord(0x80,0x08000000);b.WriteDoubleWord(0x84,0x456u<<18);
            b.WriteDoubleWord(0x80,0x0c000000);a.WriteDoubleWord(0x30,1);
            a.WriteDoubleWord(0x80,0x0c020000);
            if(a.StepLaboratoryBus()!="EQUAL_ARBITRATION_UNSUPPORTED"||a.ReadDoubleWord(0x30)!=0||
                b.ReadDoubleWord(0x30)!=0)return false;
            b.WriteDoubleWord(0x80,0x08000000);
            return a.StepLaboratoryBus()=="ACK_NO_RX_BUFFER"&&!a.HasPendingTransmission()&&!b.HasPendingTransmission();
        }

        public bool ArbitrationSelfTest()
        {
            var a=new Mpc5566FlexCan2Init();var b=new Mpc5566FlexCan2Init();
            a.ConnectLaboratoryPeer(b);
            foreach(var p in new[]{a,b}){
                p.WriteDoubleWord(0,Frz|Halt);
                p.WriteDoubleWord(0x80,0x08000000);
                p.WriteDoubleWord(0x84,0);
                p.WriteDoubleWord(0,Frz|SelfReceptionDisable);
            }
            // Initiator loses; the peer completes and the losing TX remains armed.
            a.WriteDoubleWord(0x84,0x456u<<18);b.WriteDoubleWord(0x84,0x123u<<18);
            a.WriteDoubleWord(0x80,0x0c000000);b.WriteDoubleWord(0x80,0x0c000000);
            if(a.StepLaboratoryBus()!="PEER_WON_ACK_NO_RX_BUFFER"||!a.HasPendingTransmission()||
                b.HasPendingTransmission()||a.ReadDoubleWord(0x30)!=0||b.ReadDoubleWord(0x30)!=1)return false;
            if(a.StepLaboratoryBus()!="ACK_NO_RX_BUFFER"||a.HasPendingTransmission())return false;
            a.WriteDoubleWord(0x30,1);b.WriteDoubleWord(0x30,1);
            // Equal base ID: standard data beats extended, irrespective of suffix.
            a.WriteDoubleWord(0x84,(0x123u<<18)|1);b.WriteDoubleWord(0x84,0x123u<<18);
            a.WriteDoubleWord(0x80,0x0c000000|Ide|Srr);b.WriteDoubleWord(0x80,0x0c000000);
            if(b.StepLaboratoryBus()!="ACK_NO_RX_BUFFER"||!a.HasPendingTransmission()||
                b.HasPendingTransmission()||a.ReadDoubleWord(0x30)!=0)return false;
            if(a.StepLaboratoryBus()!="ACK_NO_RX_BUFFER")return false;
            a.WriteDoubleWord(0x30,1);b.WriteDoubleWord(0x30,1);
            // Extended frames with the same base compare all 18 remaining bits.
            a.WriteDoubleWord(0x84,(0x123u<<18)|2);b.WriteDoubleWord(0x84,(0x123u<<18)|1);
            a.WriteDoubleWord(0x80,0x0c000000|Ide|Srr);b.WriteDoubleWord(0x80,0x0c000000|Ide|Srr);
            return a.StepLaboratoryBus()=="PEER_WON_ACK_NO_RX_BUFFER"&&a.HasPendingTransmission()&&
                !b.HasPendingTransmission()&&a.StepLaboratoryBus()=="ACK_NO_RX_BUFFER"&&!a.HasPendingTransmission();
        }

        public bool AdvanceBusSelfTest()
        {
            var a=new Mpc5566FlexCan2Init();var b=new Mpc5566FlexCan2Init();
            if(a.AdvanceLaboratoryBus(1)!="NO_LAB_PAIR")return false;
            a.ConnectLaboratoryPeer(b);
            foreach(var p in new[]{a,b}){
                p.WriteDoubleWord(0,Frz|Halt);
                p.WriteDoubleWord(0x80,0x08000000);
                p.WriteDoubleWord(0x84,0x123u<<18);
            }
            a.WriteDoubleWord(0,Frz|SelfReceptionDisable);
            a.WriteDoubleWord(0x80,0x0c000000);
            if(b.AdvanceLaboratoryBus(2)!="BLOCKED:0:NO_ACK_MODEL_PENDING"||
                a.AttemptsWithoutAck()!=1||!a.HasPendingTransmission())return false;
            b.WriteDoubleWord(0,Frz|SelfReceptionDisable);
            if(b.AdvanceLaboratoryBus(2)!="DRAINED:1"||a.HasPendingTransmission())return false;
            a.WriteDoubleWord(0x30,1);
            a.WriteDoubleWord(0x80,0x0c000000);b.WriteDoubleWord(0x80,0x0c000000);
            if(b.AdvanceLaboratoryBus(2)!="BLOCKED:0:EQUAL_ARBITRATION_UNSUPPORTED"||
                a.ReadDoubleWord(0x30)!=0||b.ReadDoubleWord(0x30)!=0)return false;
            b.WriteDoubleWord(0x80,0x08000000);
            b.WriteDoubleWord(0x84,0x456u<<18);b.WriteDoubleWord(0x80,0x0c000000);
            if(b.AdvanceLaboratoryBus(1)!="LIMIT:1"||a.HasPendingTransmission()||!b.HasPendingTransmission())return false;
            return a.AdvanceLaboratoryBus(2)=="DRAINED:1"&&b.AdvanceLaboratoryBus(1)=="DRAINED:0";
        }

        public bool ReceiveQueueSelfTest()
        {
            var p=new Mpc5566FlexCan2Init();
            p.WriteDoubleWord(0,Frz|Halt|2|IndividualMaskEnable);
            p.WriteDoubleWord(4,Loopback);
            for(int i=0;i<2;i++){
                p.WriteDoubleWord(0x80+16*i,0x04000000);
                p.WriteDoubleWord(0x84+16*i,0x123u<<18);
                p.WriteDoubleWord(0x880+4*i,IdMask);
            }
            p.WriteDoubleWord(0xa0,0x08000000);
            p.WriteDoubleWord(0xa4,0x123u<<18);
            p.WriteDoubleWord(0,Frz|2|IndividualMaskEnable);
            p.WriteDoubleWord(0xa0,0x0c000000);
            if(p.ReadDoubleWord(0x30)!=5)return false;
            p.WriteDoubleWord(0xa0,0x0c000000);
            if(p.ReadDoubleWord(0x30)!=7)return false;
            p.WriteDoubleWord(0xa0,0x0c000000);
            // Inspect without bus-visible CS read locks for the assertion.
            if(Code(p.mailbox[0])!=2||Code(p.mailbox[4])!=6)return false;
            p.ReadDoubleWord(0x80);p.ReadDoubleWord(8);
            p.WriteDoubleWord(0xa0,0x0c000000);
            return Code(p.mailbox[0])==2&&Code(p.mailbox[4])==6&&
                (p.mailbox[0]&0xffff)==4;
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
