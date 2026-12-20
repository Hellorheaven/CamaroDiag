namespace CamaroDiag.J2534Bridge;

internal static class NativeE39ReadSelfTests
{
    internal static int Run()
    {
        var checks=0;
        void Check(bool ok,string name)
        {
            checks++;
            if(!ok) throw new InvalidOperationException("E39 read self-test failed: "+name);
        }

        Check(NativeE39CalibrationRead.Fields.Count==7,"Exactly seven reference memory windows");
        Check(NativeE39CalibrationRead.Fields.Select(f=>f.address).Distinct().Count()==7,
            "Reference memory addresses are unique");
        foreach(var field in NativeE39CalibrationRead.Fields)
        {
            var request=NativeE39CalibrationRead.Request(field);
            Check(request.Length==7 && request[0]==0x23 &&
                request[1]==(byte)(field.address>>24) &&
                request[2]==(byte)(field.address>>16) &&
                request[3]==(byte)(field.address>>8) &&
                request[4]==(byte)field.address &&
                request[5]==0 && request[6]==field.width,
                $"Exact legacy GM request envelope for editor {field.editorNumber}");
            Check(NativeE39CalibrationRead.Allows(request),
                $"Allowlisted request accepted for editor {field.editorNumber}");
            var data=Enumerable.Range(1,field.width).Select(i=>(byte)(i*0x11)).ToArray();
            var response=new byte[]{0x63}.Concat(request.Skip(1).Take(4)).Concat(data).ToArray();
            var observed=NativeE39CalibrationRead.Classify(field,response);
            uint expected=0;
            foreach(var value in data) expected=(expected<<8)|value;
            Check(observed.status=="POSITIVE" && observed.unsignedRaw==expected,
                $"Exact echo and width decoded for editor {field.editorNumber}");
            var wrongAddress=response.ToArray();
            wrongAddress[4]^=1;
            Check(NativeE39CalibrationRead.Classify(field,wrongAddress).status=="MALFORMED",
                $"Wrong address echo rejected for editor {field.editorNumber}");
            Check(NativeE39CalibrationRead.Classify(field,response[..^1]).status=="MALFORMED",
                $"Truncated data rejected for editor {field.editorNumber}");
            Check(NativeE39CalibrationRead.Classify(field,response.Concat(new byte[]{0}).ToArray()).status=="MALFORMED",
                $"Overlong data rejected for editor {field.editorNumber}");
        }

        var first=NativeE39CalibrationRead.Fields[0];
        Check(!NativeE39CalibrationRead.Allows([0x23,0x00,0x04,0x83,0x28,0x00,0x02]),
            "Wrong width rejected");
        Check(!NativeE39CalibrationRead.Allows([0x23,0x00,0x04,0x83,0x2A,0x00,0x01]),
            "Unlisted address rejected");
        Check(!NativeE39CalibrationRead.Allows([0x23,0x00,0x04,0x83,0x28,0x01,0x01]),
            "Nonzero legacy length high byte rejected");
        Check(!NativeE39CalibrationRead.Allows([0x23,0x04,0x83,0x28,0x01]),
            "Generic UDS ALFI-shaped request rejected");
        Check(NativeE39CalibrationRead.Classify(first,[0x7F,0x23,0x78]).status=="PENDING",
            "Response-pending is not a terminal negative response");
        Check(NativeE39CalibrationRead.Classify(first,[0x7F,0x23,0x31]).status=="NEGATIVE",
            "Terminal negative response preserved");
        Check(NativeE39CalibrationRead.Classify(first,[0x7F,0x22,0x31]).status=="MALFORMED",
            "Unrelated negative response rejected");

        Check(NativeE39BootPartRead.Allows(NativeE39BootPartRead.Request()),
            "Only explicit 1A C0 boot-part request accepted");
        Check(!NativeE39BootPartRead.Allows([0x1A,0x90]),
            "VIN identity request is not a boot-part request");
        Check(!NativeE39BootPartRead.Allows([0x1A,0xC0,0x00]),
            "Extended boot-part payload rejected");
        var boot=NativeE39BootPartRead.Classify([0x5A,0xC0,0x00,0xC0,0xC0,0xDE]);
        Check(boot.status=="POSITIVE" && boot.partNumber==NativeE39BootPartRead.ReferencePart,
            "Boot-part response exact echo and big-endian value");
        Check(NativeE39BootPartRead.Classify([0x5A,0xC1,0x00,0xC0,0x80,0xDE]).status=="MALFORMED",
            "Wrong boot-part identifier rejected");
        Check(NativeE39BootPartRead.Classify([0x5A,0xC0,0x00,0xC0,0x80]).status=="MALFORMED",
            "Truncated boot-part response rejected");
        Check(NativeE39BootPartRead.Classify([0x7F,0x1A,0x78]).status=="PENDING",
            "Boot-part response-pending preserved");
        Check(NativeE39BootPartRead.Classify([0x7F,0x1A,0x31]).status=="NEGATIVE",
            "Boot-part terminal negative response preserved");
        Check(NativeE39BootPartRead.Classify([0x5A,0xC0,0,0,0,0]).status=="MALFORMED",
            "Zero boot-part placeholder rejected");

        Check(J2534Device.IsE39ReferenceReadRoute(0x7E0,0x7E8,33,false),
            "Only classic 11-bit ECM route is E39-qualified");
        Check(!J2534Device.IsE39ReferenceReadRoute(0x7E0,0x7E8,33,true),
            "29-bit route cannot advertise E39 reads");
        Check(!J2534Device.IsE39ReferenceReadRoute(0x7E0,0x7E9,33,false),
            "Wrong ECM responder cannot advertise E39 reads");
        Check(!J2534Device.IsE39ReferenceReadRoute(0x7E1,0x7E8,33,false),
            "Wrong ECM request address cannot advertise E39 reads");
        Check(!J2534Device.IsE39ReferenceReadRoute(0x7E0,0x7E8,34,false) &&
              !J2534Device.IsE39ReferenceReadRoute(0x7E0,0x7E8,63,false),
            "Other CAN protocol profiles cannot advertise E39 reads");

        Console.WriteLine($"PASS: {checks} E39 read envelope and response checks.");
        return checks;
    }
}
