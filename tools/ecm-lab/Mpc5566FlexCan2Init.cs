using System;
using Antmicro.Renode.Peripherals.Bus;

// Independent implementation of the MPC5566 FlexCAN2 configuration subset.
// NXP MPC5566RM rev 2, ch.22, pp.22-6, 22-10..13, 22-17..18.
// No CAN frame exchange, IRQ assertion, timer progression or ACK fabrication.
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
        private uint timer;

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
            interruptMaskHigh=interruptMaskLow=timer=0;
        }
        private static bool MailboxOffset(long offset){return offset>=0x80&&offset<0x480&&(offset&3)==0;}
        private static bool MaskOffset(long offset){return offset>=0x880&&offset<0x980&&(offset&3)==0;}
        private static Exception Unsupported(long offset)
        {
            return new NotSupportedException("MPC5566 FlexCAN2 init-only: unsupported access at 0x"+offset.ToString("X"));
        }
        private void RequireFreeze(long offset)
        {
            if(!Frozen)throw Unsupported(offset);
        }
        private void WriteConfiguration(uint value)
        {
            // Instantaneous handshake is a model assumption; only config
            // and disabled/frozen modes are implemented. Refuse normal mode.
            uint next=value&Writable;
            if((value&SoftReset)!=0){
                configuration=(configuration&~Mdis)|(next&Mdis);
                ResetLogic(true);
                return;
            }
            if((next&Mdis)==0&&(next&(Frz|Halt))!=(Frz|Halt))
                throw new NotSupportedException("MPC5566 FlexCAN2 normal/loopback mode not implemented");
            if(!Frozen&&(next&MaxMb)!=(configuration&MaxMb))
                throw new InvalidOperationException("MAXMB requires freeze mode");
            configuration=next;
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
            RequireFreeze(offset);
            if(offset==8)return timer;
            // No frame activity in freeze mode: no buffer interrupt events.
            if(offset==0x2c||offset==0x30)return 0;
            if(MailboxOffset(offset)){
                int i=(int)((offset-0x80)/4);
                if(!mailboxKnown[i])throw new InvalidOperationException("Undefined FlexCAN mailbox word");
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
            RequireFreeze(offset);
            switch(offset){
                case 4: control=value&0xfffffcff;return;
                case 8: timer=value&0xffff;return;
                case 0x10:globalMask=value&IdMask;return;
                case 0x14:mask14=value&IdMask;return;
                case 0x18:mask15=value&IdMask;return;
                case 0x24:interruptMaskHigh=value;return;
                case 0x28:interruptMaskLow=value;return;
                // W1C flags, no pending events in this configuration-only model.
                case 0x2c:case 0x30:return;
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
