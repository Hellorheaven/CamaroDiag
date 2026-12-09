namespace CamaroDiag.J2534Bridge;

/// <summary>Pure offline protocol vectors. These tests do not communicate with a vehicle.</summary>
internal static class ObdJ1979PidSupportSelfTests
{
    internal static int Run()
    {
        var count = 0;
        void Check(bool condition, string name)
        {
            count++;
            if (!condition)
                throw new InvalidOperationException("J1979 PID support: " + name);
        }
        void Reject<T>(Action action, string name) where T : Exception
        {
            var thrown = false;
            try { action(); }
            catch (T) { thrown = true; }
            Check(thrown, name);
        }

        var request = ObdJ1979PidSupport.BuildRequest(0x01, 0x00);
        Check(request.SequenceEqual(new byte[] {0x01, 0x00}), "Mode 01 supported page query.");
        Reject<ArgumentException>(() =>
            ObdJ1979PidSupport.BuildRequest(0x01, 0x00, 0x01),
            "Core builder must reject Mode 01 freeze-frame arguments.");
        var page = ObdJ1979PidSupport.Decode(request,
            [0x41, 0x00, 0x80, 0x10, 0x00, 0x01]);
        Check(page.Mode == 1 && page.RequestedBase == 0 &&
            page.SupportedPids.SequenceEqual(new byte[] {0x01, 0x0C, 0x20}) &&
            page.HasNextPage,
            "MSB-first bit numbering and next page indicated only by PID 20.");
        Reject<NotSupportedException>(() =>
            ((IList<byte>)page.SupportedPids)[0] = 0x7F,
            "Observed supported PIDs cannot be replaced by a caller.");
        Check(page.SupportedPids.SequenceEqual(new byte[] {0x01, 0x0C, 0x20}) &&
            page.HasNextPage, "Attempted mutation does not change support selection.");
        var noNext = ObdJ1979PidSupport.Decode(
            [0x01, 0x20], [0x41, 0x20, 0x80, 0, 0, 0]);
        Check(noNext.SupportedPids.SequenceEqual(new byte[] {0x21}) &&
            !noNext.HasNextPage, "Next page not assumed when next-page bit is clear.");
        var freeze = ObdJ1979PidSupport.Decode(
            [0x02, 0x40, 0x00], [0x42, 0x40, 0x00, 0x40, 0, 0, 0]);
        Check(freeze.Mode == 2 && freeze.FreezeFrameNumber == 0 &&
            freeze.SupportedPids.SequenceEqual(new byte[] {0x42}),
            "Mode 02 page 40 uses the same support bitmap ordering.");
        Check(ObdJ1979PidSupport.BuildRequest(0x02, 0x40, 0x02)
            .SequenceEqual(new byte[] {0x02, 0x40, 0x02}),
            "Mode 02 request carries explicit freeze-frame index.");
        Reject<InvalidDataException>(() =>
            ObdJ1979PidSupport.Decode([0x02, 0x40, 0x02],
                [0x42, 0x40, 0x00, 0x40, 0, 0, 0]),
            "Mode 02 response must echo the requested freeze-frame index.");
        Reject<ArgumentException>(() =>
            ObdJ1979PidSupport.Decode([0x02, 0x40],
                [0x42, 0x40, 0, 0, 0, 0, 0]),
            "Mode 02 request without frame index rejected.");
        var empty = ObdJ1979PidSupport.Decode(
            [0x01, 0x60], [0x41, 0x60, 0, 0, 0, 0]);
        Check(empty.SupportedPids.Count == 0 && !empty.HasNextPage,
            "Empty support bitmap is valid and terminal.");
        Reject<ArgumentException>(() =>
            ObdJ1979PidSupport.BuildRequest(0x03, 0),
            "Mode without support bitmap is rejected.");
        Reject<ArgumentException>(() =>
            ObdJ1979PidSupport.BuildRequest(0x01, 0x21),
            "Unaligned page is rejected.");
        Reject<ArgumentException>(() =>
            ObdJ1979PidSupport.Decode([0x01, 0x00, 0], [0x41, 0, 0, 0, 0, 0]),
            "Additional request parameters are rejected.");
        Reject<InvalidDataException>(() =>
            ObdJ1979PidSupport.Decode([0x01, 0x00],
                [0x41, 0x20, 0, 0, 0, 0]),
            "Wrong echoed base PID is rejected.");
        Reject<InvalidDataException>(() =>
            ObdJ1979PidSupport.Decode([0x01, 0x00],
                [0x41, 0, 0, 0, 0]),
            "Truncated bitmap rejected.");
        Reject<InvalidDataException>(() =>
            ObdJ1979PidSupport.Decode([0x01, 0x00],
                [0x41, 0, 0, 0, 0, 0, 0]),
            "Excess bitmap bytes rejected.");
        var lastPage = ObdJ1979PidSupport.Decode(
            [0x01, 0xE0], [0x41, 0xE0, 0x80, 0, 0, 0]);
        Check(lastPage.SupportedPids.SequenceEqual(new byte[] { 0xE1 }) &&
            !lastPage.HasNextPage, "Final PID support page does not wrap to 00.");
        Reject<InvalidDataException>(() =>
            ObdJ1979PidSupport.Decode([0x01, 0xE0],
                [0x41, 0xE0, 0, 0, 0, 1]),
            "PID 100 must not silently wrap beyond FF.");
        Reject<InvalidDataException>(() =>
            ObdJ1979PidSupport.Decode([0x01, 0x00],
                [0x7F, 0x01, 0x12]),
            "Negative response cannot be mistaken for an empty page.");
        // Every CAN inventory service obeys identical page boundaries,
        // independent of the namespace of the advertised identifiers.
        foreach(byte mode in new byte[]{1,2,6,8,9}){
            for(int pageBase=0;pageBase<=0xe0;pageBase+=32){
                byte frame=mode==2?(byte)17:(byte)0;
                var q=ObdJ1979PidSupport.BuildRequest(mode,(byte)pageBase,frame);
                var row=new byte[q.Length+4];
                row[0]=(byte)(mode+0x40);row[1]=(byte)pageBase;
                if(mode==2)row[2]=frame;
                for(int tail=0;tail<256;tail++){
                    row[^1]=(byte)tail;
                    if(pageBase==0xe0&&(tail&1)!=0){
                        Reject<InvalidDataException>(()=>ObdJ1979PidSupport.Decode(q,row),"Terminal page overflow");
                        continue;
                    }
                    var decoded=ObdJ1979PidSupport.Decode(q,row);
                    var expected=Enumerable.Range(0,8).Where(bit=>(tail&(0x80>>bit))!=0)
                        .Select(bit=>(byte)(pageBase+25+bit));
                    Check(decoded.Mode==mode&&decoded.RequestedBase==pageBase&&
                        decoded.FreezeFrameNumber==(mode==2?(byte?)frame:null)&&
                        decoded.SupportedPids.SequenceEqual(expected)&&decoded.HasNextPage==((tail&1)!=0),
                        "Shared inventory namespace and bit numbering");
                }
                Reject<InvalidDataException>(()=>ObdJ1979PidSupport.Decode(q,row[..^1]),"Truncated inventory");
                Reject<InvalidDataException>(()=>ObdJ1979PidSupport.Decode(q,[..row,0]),"Oversized inventory");
            }
        }
        return count;
    }
}
