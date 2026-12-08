using System.Globalization;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// A strictly scoped interpretation of one SAE J1979 application reply after
/// real ISO-TP transport. This is independent of the actual adapter/vehicle:
/// no VIN, PID scaling or ECU capability is inferred without a valid reply.
/// </summary>
internal static class ObdJ1979Interpretation
{
    internal sealed record Result(string Description, bool Positive, byte Service);

    internal static Result Interpret(ReadOnlySpan<byte> request,
        ReadOnlySpan<byte> response)
    {
        // A positive reply for a different PID/monitor/test is not proof
        // of success even when the service byte itself matches.
        var multiplePids = request.Length > 2 && request[0] == 0x01 ||
            request.Length > 3 && request[0] == 0x02;
        var echoesIdentifier = request.Length >= 2 &&
            request[0] is 0x01 or 0x02 or 0x06 or 0x08 or 0x09;
        var reply = ObdJ1979Transaction.Decode(request, response,
            expectIdentifierEcho: echoesIdentifier && !multiplePids);
        if (reply.Kind == ObdJ1979Transaction.ReplyKind.Negative)
            return new Result(
                $"SAE J1979 service 0x{reply.Service:X2} negative response NRC=0x{reply.NegativeResponseCode:X2}",
                false, reply.Service);

        if (multiplePids)
            return InterpretMultiplePids(request, reply);

        if (request.Length == 2 && request[0] == 0x06)
        {
            if (request[1] % 0x20 == 0)
            {
                var page = ObdJ1979Mode06.DecodeAvailability(request, response);
                return new Result(
                    $"SAE J1979 Mode 06 MID page=0x{page.BaseId:X2} " +
                    $"supported={string.Join(",", page.MonitorIds.Select(x => x.ToString("X2")))} " +
                    $"next={page.HasNextPage}", true, reply.Service);
            }
            var tests = ObdJ1979Mode06.DecodeTests(request, response);
            return new Result(
                $"SAE J1979 Mode 06 MID=0x{request[1]:X2} " +
                $"tests={tests.Count} " +
                string.Join("; ", tests.Select(FormatMonitorTest)) +
                " (no monitor pass verdict)",
                true, reply.Service);
        }

        if (request.Length == 2 && request[0] == 0x01 && request[1] == 0x01)
        {
            var status = ObdJ1979MonitorStatus.Decode(response);
            return new Result(ObdJ1979MonitorStatus.Format(status), true, reply.Service);
        }

        if (request.Length == 3 && request[0] == 0x02 && request[1] == 0x02)
        {
            if (reply.Data.Length != 4 || reply.Data[1] != request[2])
                throw new InvalidDataException("Incorrect freeze-frame number or DTC length.");
            var code = System.Buffers.Binary.BinaryPrimitives.ReadUInt16BigEndian(reply.Data.AsSpan(2));
            var display = code == 0 ? "none" : ObdJ1979Dtc.Decode(code).Display;
            return new Result($"SAE J1979 freeze-frame={request[2]} DTC={display}", true, reply.Service);
        }

        if (request[0] is 0x01 or 0x02 &&
            request.Length >= 2 && request[1] <= 0xE0 &&
            request[1] % 0x20 == 0)
        {
            var page = ObdJ1979PidSupport.Decode(request, response);
            return new Result(
                $"SAE J1979 mode 0x{page.Mode:X2} PID page=0x{page.RequestedBase:X2} " +
                $"supported={string.Join(",", page.SupportedPids.Select(x => x.ToString("X2")))} " +
                $"next={page.HasNextPage}" +
                (page.FreezeFrameNumber is byte n ? $" freeze-frame={n}" : ""),
                true, reply.Service);
        }

        // Only frame 00 has the standard diagnostic data definitions in
        // the supported classic freeze-frame campaign. Additional frames
        // retain their ECU-specific bytes until an applicable definition exists.
        if (request.Length == 3 && request[0] == 2)
        {
            if (reply.Data.Length <= 2 || reply.Data[1] != request[2])
                throw new InvalidDataException("Incorrect freeze-frame number or missing data.");
            if(request[2]!=0)
                return new Result($"SAE J1979 freeze-frame={request[2]} PID={request[1]:X2} "+
                    $"RAW={Convert.ToHexString(reply.Data.AsSpan(2))} (manufacturer definition unverified)",
                    true,reply.Service);
        }

        if (request.Length == 2 && request[0] == 9 &&
            ObdJ1979ExtendedVehicleInfo.IsCanExtended(request[1]))
        {
            var extended = ObdJ1979ExtendedVehicleInfo.Can(request[1],response);
            return new Result(ObdJ1979ExtendedVehicleInfo.Format(extended),true,reply.Service);
        }

        if (request.Length == 2 && request[0] == 0x09 &&
            request[1] <= 0xE0 && request[1] % 0x20 == 0)
        {
            var page = ObdJ1979VehicleInfo.DecodeSupportedPage(request, response);
            return new Result(
                $"SAE J1979 Mode 09 page=0x{page.BaseInfoType:X2} available InfoTypes=" +
                string.Join(",", page.InfoTypes.Select(x => x.ToString("X2"))) +
                $" next={page.HasNextPage}", true, reply.Service);
        }
        if (request.Length == 2 && request[0] == 0x09 && request[1] == 0x04)
        {
            var identifiers = ObdJ1979VehicleInfo.DecodeCalibrationIds(response);
            // A positive service echo with no identification records is not a successful identity read.
            if (identifiers.Identifiers.Count == 0)
                throw new InvalidDataException("Mode 09 CALID response contains no identification records.");
            return new Result(
                $"SAE J1979 CALID count={identifiers.Identifiers.Count} values=" +
                string.Join(",", identifiers.Identifiers), true, reply.Service);
        }
        if (request.Length == 2 && request[0] == 0x09 && request[1] == 0x06)
        {
            var values = ObdJ1979VehicleInfo.DecodeCvns(response);
            if (values.HexValues.Count == 0)
                throw new InvalidDataException("Mode 09 CVN response contains no identification records.");
            return new Result(
                $"SAE J1979 CVN count={values.HexValues.Count} raw=" +
                string.Join(",", values.HexValues) +
                " (not manufacturer authenticity evidence)", true, reply.Service);
        }

        if (request.Length == 2 && request[0] == 0x09 && request[1] == 0x0A)
        {
            var name = ObdJ1979VehicleInfo.DecodeEcuName(response);
            return new Result($"SAE J1979 ECU={name}", true, reply.Service);
        }

        if (request.Length == 2 && request[0] == 0x09 && request[1] == 0x02)
        {
            var vin = ObdJ1979Vin.DecodeIsoTp(response);
            return new Result($"SAE J1979 VIN={vin}", true, reply.Service);
        }

        if (request.Length == 1 && request[0] is 0x03 or 0x07 or 0x0A)
        {
            var codes = ObdJ1979Dtc.DecodeCanCounted(reply.Data);
            return new Result(
                $"SAE J1979 DTC mode=0x{reply.Service:X2} " +
                $"count={codes.Count} codes={string.Join(",", codes.Select(x => x.Display))}",
                true, reply.Service);
        }

        if (request[0] is 0x01 or 0x02 &&
            request.Length == (request[0] == 0x02 ? 3 : 2))
        {
            if (request[0] == 1 && ObdJ1979Status.Width(request[1]) is not null)
            {
                var states=ObdJ1979Status.DecodeResponse(request,response)
                    ?? throw new InvalidDataException("Invalid categorical PID record.");
                if(ObdJ1979MultiSignal.Width(request[1]) is not null){
                    var values=ObdJ1979MultiSignal.DecodeResponse(request,response)
                        ?? throw new InvalidDataException("Invalid multi-signal PID record.");
                    return new Result(ObdJ1979Status.Format(states)+"; "+ObdJ1979MultiSignal.Format(values),true,reply.Service);
                }
                return new Result(ObdJ1979Status.Format(states),true,reply.Service);
            }
            if (request[0] == 1 && ObdJ1979MultiSignal.Width(request[1]) is not null)
            {
                var signals=ObdJ1979MultiSignal.DecodeResponse(request,response)
                    ?? throw new InvalidDataException("Invalid multi-signal PID record.");
                return new Result(ObdJ1979MultiSignal.Format(signals),true,reply.Service);
            }
            if(ObdJ1979OperatingContext.IsTrim(request[1])){
                var trim=ObdJ1979OperatingContext.DecodeTrim(request.ToArray(),response[(request[0]==2?3:2)..].ToArray(),null)
                    ?? throw new InvalidDataException("Invalid fuel trim width.");
                return new Result(string.Join("; ",trim.Signals.Select(signal=>signal.Name+"="+
                    (signal.Number is double number?number.ToString("0.###",CultureInfo.InvariantCulture)+" %":
                        "RAW="+signal.RawEncoded.ToString("X2",CultureInfo.InvariantCulture)))),true,reply.Service);
            }
            if(request[0]==1&&ObdJ1979ScalingContext.IsConfiguration(request[1])){
                var data=response[2..];
                if(!ObdJ1979ScalingContext.ValidConfiguration(request[1],data))
                    throw new InvalidDataException("Invalid equipment scaling configuration.");
                // Configurations are not live sensor measurements; retain the
                // exact bytes for the ECU-local contextual range decoder.
                return new Result($"PID {request[1]:X2} CONFIGURATION RAW={Convert.ToHexString(data)}",true,reply.Service);
            }
            if(request[0]==1&&request[1]==0x41){
                var cycle=ObdJ1979OperatingContext.DecodeCycle(response[2..].ToArray(),null)
                    ?? throw new InvalidDataException("Invalid monitoring-cycle record.");
                return new Result("PID 41 RAW="+cycle.RawHex,true,reply.Service);
            }
            var value = ObdJ1979PidValues.Decode(request, response);
            if (value is not null)
                return new Result(ObdJ1979PidValues.Format(value),
                    true, reply.Service);
        }

        // Unknown PID value remains raw. Refrain from manufacturing units,
        // defaulting an absent value to zero, or treating a positive answer
        // as proof that the requested actuation/programming took effect.
        return new Result(
            $"SAE J1979 positive response mode=0x{reply.Service:X2} " +
            $"data={Convert.ToHexString(reply.Data)} (raw, no scaling or ECU effect verified)",
            true, reply.Service);
    }
    private static string FormatMonitorTest(ObdJ1979Mode06.Test test)
    {
        string encoded = $"TID=0x{test.TestId:X2} UASID=0x{test.UnitScalingId:X2} " +
            $"raw={test.Value} min={test.Minimum} max={test.Maximum}";
        var monitor=ObdJ1979Mode06.MonitorKey(test.MonitorId);
        var key=ObdJ1979Mode06.TestKey2011(test.MonitorId,test.TestId,test.UnitScalingId);
        if(monitor is not null)encoded+=$" monitor={monitor}";
        if(ObdJ1979Mode06.MonitorKey2011(test.MonitorId) is { } modernMonitor)
            encoded+=$" monitor_2011={modernMonitor} monitor_definition={ObdJ1979Mode06.Monitor2011Definition}";
        var identity=ObdJ1979Mode06.TestIdentity2011(test.MonitorId,test.TestId,test.UnitScalingId);
        if(key is not null)encoded+=$" test={key}";
        else if(identity=="STANDARD_UNMATCHED")
            encoded+=" test_2011=UNMATCHED";
        encoded+=$" TEST_IDENTITY_2011={identity}";
        var value=test.Scaled??ObdJ1979Mode06.DecodeAdditional2011(test.UnitScalingId,
            test.Value,test.Minimum,test.Maximum);
        if(value is not null){
            encoded+=FormattableString.Invariant(
                $" value={value.Value:G} min_scaled={value.Minimum:G} max_scaled={value.Maximum:G} unit={value.Unit}");
            if(test.Scaled is null)encoded+=$" definition={value.Definition}";
        }
        var gm=ObdJ1979Mode06.FindGmCandidate(test.MonitorId,test.TestId,test.UnitScalingId);
        if(gm is null){
            if(ObdJ1979Mode06.FindGmPairWarning(test.MonitorId,test.TestId) is { } warning &&
                ObdJ1979Mode06.FindGmNote(warning.Footnote) is { } pairNote)
                encoded+=$" GM_PAIR_WARNING={warning.Issue} GM_REFERENCE={ObdJ1979Mode06.GmMode06Reference}"+
                    $" GM_FOOTNOTE={warning.Footnote} GM_NOTE_SCOPE={pairNote.Scope}"+
                    $" GM_NOTE_EFFECT={pairNote.Effect} GM_APPLICABILITY=UNVERIFIED";
            return encoded;
        }
        encoded+=$" GM_CANDIDATE={gm.Key} GM_REFERENCE={ObdJ1979Mode06.GmMode06Reference}";
        if(gm.Footnote is int footnote){
            encoded+=$" GM_FOOTNOTE={footnote}";
            if(ObdJ1979Mode06.FindGmNote(footnote) is { } note)
                encoded+=$" GM_NOTE_SCOPE={note.Scope} GM_NOTE_EFFECT={note.Effect}";
        }
        encoded+=" GM_APPLICABILITY=UNVERIFIED";
        if(ObdJ1979Mode06.DecodeGmReferenceScale(test.MonitorId,test.TestId,test.UnitScalingId,
            test.Value,test.Minimum,test.Maximum) is { } scale)
            encoded+=FormattableString.Invariant(
                $" GM_VALUE={scale.Value:G} GM_MIN={scale.Minimum:G} GM_MAX={scale.Maximum:G} GM_UNIT={scale.Unit}");
        return encoded;
    }

    private static Result InterpretMultiplePids(ReadOnlySpan<byte> request, ObdJ1979Transaction.Reply reply)
    {
        var freeze = reply.Service == 0x02;
        var keySize = freeze ? 2 : 1;
        if ((request.Length - 1) % keySize != 0 || request.Length > 7)
            throw new ArgumentException("Invalid number of CAN Mode 01/02 request parameters.");

        var pending = new List<(byte Pid, byte Frame)>();
        for (int i = 1; i < request.Length; i += keySize)
            pending.Add((request[i], freeze ? request[i + 1] : (byte)0));
        if (pending.Any(k => k.Pid % 32 == 0) && pending.Any(k => k.Pid % 32 != 0))
            throw new ArgumentException("PID support pages and data values require separate requests.");
        if (reply.Data.Length == 0)
            throw new InvalidDataException("Missing SAE J1979 PID records.");

        // ECUs may omit unsupported parameters or return the requested records
        // in any order. Remove one occurrence per response, including duplicates.
        var records = new List<string>();
        for (var position = 0; position < reply.Data.Length;)
        {
            var field = reply.Data.AsSpan(position);
            if (field.Length < keySize) throw new InvalidDataException("Truncated PID identifier.");
            var pid = field[0];
            var frame = freeze ? field[1] : (byte)0;
            if (!pending.Remove((pid, frame)))
                throw new InvalidDataException("Unexpected PID, frame number or excess duplicate.");
            int? length = pid % 32 == 0 || (!freeze && (pid is 0x01 or 0x41 or 0x4F or 0x50)) ? 4 :
                freeze && pid == 0x02 ? 2 : freeze && frame!=0 ? null : ObdJ1979OperatingContext.IsTrim(pid)?null:ObdJ1979PidValues.DataLength(pid) ??
                    (freeze?null:ObdJ1979MultiSignal.Width(pid) ?? ObdJ1979Status.Width(pid));
            if (length is null)
            {
                // Without the data width there is no unambiguous next identifier.
                records.Add($"unparsed-from-PID={pid:X2}"+(freeze?$" freeze-frame={frame}":"")+
                    $" raw={Convert.ToHexString(field)}");
                return new Result(string.Join("; ", records), true, reply.Service);
            }
            var recordLength = keySize + length.Value;
            if (field.Length < recordLength)
                throw new InvalidDataException("Truncated SAE J1979 PID data.");
            byte[] singleRequest = freeze ? [reply.Service, pid, frame] : [reply.Service, pid];
            byte[] singleResponse = new byte[1 + recordLength];
            singleResponse[0] = (byte)(reply.Service + 0x40);
            field[..recordLength].CopyTo(singleResponse.AsSpan(1));
            records.Add(Interpret(singleRequest, singleResponse).Description);
            position += recordLength;
        }
        if (pending.Count > 0)
            records.Add("not-returned=" + string.Join(",", pending.Select(key =>
                freeze ? $"{key.Pid:X2}/{key.Frame:X2}" : $"{key.Pid:X2}")));
        return new Result(string.Join("; ", records), true, reply.Service);
    }

}
