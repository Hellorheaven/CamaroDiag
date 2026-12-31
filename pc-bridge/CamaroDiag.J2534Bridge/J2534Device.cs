using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Minimal SAE J2534-1 PassThru provider for ISO 15765-2 CAN.
/// The installed adapter vendor DLL remains responsible for hardware access and timing.
/// </summary>
internal sealed partial class J2534Device : IDisposable
{
    private const uint ProtocolIso15765 = 6;
    private const uint ProtocolSwIso15765 = 0x8007;
    private const uint FlowControlFilter = 3;
    private const uint StatusNoError = 0;
    private const uint ErrorTimeout = 0x09;
    private const uint ErrorBufferEmpty = 0x10;
    private const uint Can29BitId = 0x100;
    private const uint Iso15765FramePad = 0x40;
    private const uint NonPayloadRxStatus = 0x1F; // SAE J2534-1 04.04: echo, start, break, transmit, padding error
    private const uint Iso15765ExtendedAddress = 0x80;
    private const int MaxData = 4128;

    [StructLayout(LayoutKind.Sequential, Pack = 4)]
    private struct PassThruMsg
    {
        public uint ProtocolId;
        public uint RxStatus;
        public uint TxFlags;
        public uint Timestamp;
        public uint DataSize;
        public uint ExtraDataIndex;
        [MarshalAs(UnmanagedType.ByValArray, SizeConst = MaxData)]
        public byte[] Data;
    }

    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    private delegate uint PassThruOpenDelegate(IntPtr name, out uint deviceId);
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    private delegate uint PassThruCloseDelegate(uint deviceId);
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    private delegate uint PassThruConnectDelegate(uint deviceId, uint protocolId, uint flags, uint baudRate, out uint channelId);
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    private delegate uint PassThruDisconnectDelegate(uint channelId);
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    private delegate uint PassThruStartMsgFilterDelegate(uint channelId, uint filterType,
        ref PassThruMsg mask, ref PassThruMsg pattern, ref PassThruMsg flowControl, out uint filterId);
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    private delegate uint PassThruStopMsgFilterDelegate(uint channelId, uint filterId);
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    private delegate uint PassThruWriteMsgsDelegate(uint channelId, [In] PassThruMsg[] messages, ref uint count, uint timeout);
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    private delegate uint PassThruReadMsgsDelegate(uint channelId, [In, Out] PassThruMsg[] messages, ref uint count, uint timeout);
    [UnmanagedFunctionPointer(CallingConvention.StdCall, CharSet = CharSet.Ansi)]
    private delegate uint PassThruGetLastErrorDelegate(StringBuilder description);

    private readonly J2534Adapter _adapter;
    private readonly J2534MemoryReadScope? _memoryReadScope;
    private bool _memoryReadVinVerified;
    private IntPtr _library;
    private PassThruOpenDelegate? _open;
    private PassThruCloseDelegate? _close;
    private PassThruConnectDelegate? _connect;
    private PassThruDisconnectDelegate? _disconnect;
    private PassThruStartMsgFilterDelegate? _startFilter;
    private PassThruStopMsgFilterDelegate? _stopFilter;
    private PassThruWriteMsgsDelegate? _write;
    private PassThruReadMsgsDelegate? _read;
    private PassThruGetLastErrorDelegate? _getLastError;
    private uint _deviceId;
    private uint _channelId;
    private uint _protocolId = ProtocolIso15765;
    private uint? _filterId;
    private int _requestCanId;
    private int _responseCanId;
    private bool _can29Bit;
    private int _protocolNumber;
    private bool _deviceOpened;
    private bool _channelConnected;
    private bool _opened;
    private byte[]? _automaticDiscoveryReply;
    internal byte[]? AutomaticDiscoveryReply => _automaticDiscoveryReply?.ToArray();

    public J2534Device(J2534Adapter adapter, J2534MemoryReadScope? memoryReadScope = null)
    {
        _adapter = adapter;
        _memoryReadScope = memoryReadScope;
    }

    public string AdapterName => _adapter.Name;
    public string DriverPath => _adapter.FunctionLibrary;
    public bool IsOpen => _opened;
    public string ResponseCanIdLabel => _responseCanId.ToString(_can29Bit ? "X8" : "X3");
    public bool IsStandardObdReadEnabled => _opened && StandardObdPhysicalPolicy.SupportsChannel(
        _requestCanId, _responseCanId, _protocolNumber);
    public bool IsPrimaryStandardObdChannel => _opened && StandardObdPhysicalPolicy.SupportsPrimaryChannel(
        _requestCanId, _responseCanId, _protocolNumber);
    public bool IsMemoryReadEnabled => _memoryReadScope != null && _memoryReadVinVerified;

    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    private delegate uint ReadVoltageIoctl(uint deviceId, uint ioctlId, IntPtr input, out uint millivolts);

    public uint? ReadBatteryMillivolts()
    {
        EnsureOpen();
        if (!NativeLibrary.TryGetExport(_library, "PassThruIoctl", out var entry)) return null;
        var ioctl = Marshal.GetDelegateForFunctionPointer<ReadVoltageIoctl>(entry);
        const uint readVBatt = 0x03;
        return ioctl(_deviceId, readVBatt, IntPtr.Zero, out var value) == StatusNoError ? value : null;
    }

    internal static int ProfileBaudRate(int protocolNumber) => protocolNumber switch
    {
        33 or 34 => 500000,
        35 or 36 => 250000,
        63 or 64 => 33333,
        _ => throw new ArgumentOutOfRangeException(nameof(protocolNumber),
            "Supported profiles: 33-36 HS-CAN, 63-64 GM SW-CAN.")
    };

    // SAE J2534-2 pin-switched protocol uses J1962_PINS. Pin 1 occupies
    // the high byte, low byte zero (there is no CAN-L conductor).
    internal const uint GmSingleWirePins = 0x0100;
    [StructLayout(LayoutKind.Sequential)]
    private struct PinConfigList
    {
        public uint Count;
        public IntPtr Config;
    }
    private void SelectGmSingleWirePin()
    {
        if (!NativeLibrary.TryGetExport(_library, "PassThruIoctl", out var entry))
            throw new NotSupportedException("SW_ISO15765_PS requires pin-selection IOCTL support.");
        var ioctl = Marshal.GetDelegateForFunctionPointer<NativeBenchIoctl>(entry);
        const uint setConfig = 0x02;
        const int j1962Pins = 0x8001;
        var config = Marshal.AllocHGlobal(8);
        IntPtr list = IntPtr.Zero;
        try
        {
            Marshal.WriteInt32(config,0,j1962Pins);
            Marshal.WriteInt32(config,4,(int)GmSingleWirePins);
            list=Marshal.AllocHGlobal(Marshal.SizeOf<PinConfigList>());
            Marshal.StructureToPtr(new PinConfigList{Count=1,Config=config},list,false);
            Check(ioctl(_channelId,setConfig,list,IntPtr.Zero),
                "PassThruIoctl(SET_CONFIG J1962_PINS=0100)");
        }
        finally
        {
            if(list!=IntPtr.Zero)Marshal.FreeHGlobal(list);
            Marshal.FreeHGlobal(config);
        }
    }

    internal sealed class DiscoveryProfileRejectedException(uint status) :
        IOException($"J2534 driver rejected this discovery profile (0x{status:X8}).")
    { }

    // J2534-1 04.04 PassThruConnect: invalid protocol, flags or baud rate.
    // Generic failure, device disconnect and resource conflicts reported through
    // other codes do not authorize another automatic probe.
    internal static bool IsDiscoveryProfileRejection(uint status) =>
        status is 0x03 or 0x06 or 0x19;

    /// <summary>
    /// Probe only the two HS-CAN ISO15765 profiles matching the operator's
    /// explicit CAN-ID width. A profile is selected only after a fresh,
    /// correlated Mode 01 PID 00 positive response from the requested ECU ID.
    /// SW-CAN remains manual because it requires a dedicated pin configuration.
    /// </summary>
    internal int OpenAutomatic(int requestCanId, int responseCanId, bool can29Bit,
        Action ensureCurrent)
    {
        if (_memoryReadScope is not null)
            throw new InvalidOperationException(
                "Automatic J2534 discovery cannot be used with a profile-bound ECU memory scope.");

        _automaticDiscoveryReply = null;
        var candidates = AutomaticProfileCandidates(can29Bit);
        var confirmedProfiles = new List<int>();

        // Check every width-compatible HS-CAN candidate. Selecting the first
        // responder would hide an ambiguous physical setup.
        foreach (var candidate in candidates)
        {
            ensureCurrent();
            try
            {
                Open(requestCanId, responseCanId, can29Bit, candidate, automaticDiscovery: true);
                if (ConfirmStandardObdProfile(1800, ensureCurrent) is not null)
                    confirmedProfiles.Add(candidate);
                CloseChecked();
            }
            catch (DiscoveryProfileRejectedException)
            {
                // Only the documented PassThruConnect profile-rejection statuses
                // permit trying the next candidate.
                continue;
            }
            catch
            {
                if (_library != IntPtr.Zero || _deviceOpened || _channelConnected || _opened)
                    CloseChecked();
                throw;
            }
        }

        if (confirmedProfiles.Count != 1)
            throw new InvalidOperationException(confirmedProfiles.Count == 0
                ? "No compatible HS-CAN J2534 profile returned a complete positive Mode 01 PID 00 response."
                : "More than one HS-CAN J2534 profile returned a positive ECU response; automatic selection is ambiguous. Use the manual profile selection.");

        // Reopen and reconfirm the unique candidate after all other candidate
        // channels have been closed. The retained evidence belongs to this final
        // channel, not to an earlier probe or a previous connection generation.
        ensureCurrent();
        var selected = confirmedProfiles[0];
        try
        {
            Open(requestCanId, responseCanId, can29Bit, selected, automaticDiscovery: true);
            var reply = ConfirmStandardObdProfile(1800, ensureCurrent);
            if (reply is null)
                throw new InvalidOperationException(
                    "The uniquely responding J2534 profile did not answer the final confirmation request.");
            _automaticDiscoveryReply = reply;
            return selected;
        }
        catch
        {
            if (_library != IntPtr.Zero || _deviceOpened || _channelConnected || _opened)
                CloseChecked();
            throw;
        }
    }

    internal static int[] AutomaticProfileCandidates(bool can29Bit) =>
        can29Bit ? new[] { 34, 36 } : new[] { 33, 35 };

    public void Open(int requestCanId, int responseCanId, bool can29Bit, int protocolNumber,
        bool automaticDiscovery = false)
    {
        if (_opened) Close();
        _memoryReadVinVerified = false;
        if (_memoryReadScope != null &&
            !_memoryReadScope.MatchesChannel(requestCanId, responseCanId, protocolNumber))
            throw new UnauthorizedAccessException(
                "Configured CAN IDs and protocol do not match the VIN-bound memory read profile.");
        var isSwCan = protocolNumber is 63 or 64;
        var maxId = can29Bit ? 0x1FFFFFFF : 0x7FF;
        var baudRate = ProfileBaudRate(protocolNumber);
        _protocolId = isSwCan ? ProtocolSwIso15765 : ProtocolIso15765;
        var expects29Bit = protocolNumber is 34 or 36 or 64;
        if (can29Bit != expects29Bit)
            throw new ArgumentException("CAN profile 33/35/63 requires 11-bit IDs; profile 34/36/64 requires 29-bit IDs.");
        if (requestCanId < 0 || responseCanId < 0 || requestCanId > maxId || responseCanId > maxId ||
            requestCanId == responseCanId)
            throw new ArgumentOutOfRangeException(nameof(requestCanId), "CAN identifiers do not match the selected 11/29-bit format.");
        _requestCanId = requestCanId;
        _responseCanId = responseCanId;
        _can29Bit = can29Bit;
        _protocolNumber = protocolNumber;

        try
        {
            _library = NativeLibrary.Load(_adapter.FunctionLibrary);
            _open = Load<PassThruOpenDelegate>("PassThruOpen");
            _close = Load<PassThruCloseDelegate>("PassThruClose");
            _connect = Load<PassThruConnectDelegate>("PassThruConnect");
            _disconnect = Load<PassThruDisconnectDelegate>("PassThruDisconnect");
            _startFilter = Load<PassThruStartMsgFilterDelegate>("PassThruStartMsgFilter");
            _stopFilter = Load<PassThruStopMsgFilterDelegate>("PassThruStopMsgFilter");
            _write = Load<PassThruWriteMsgsDelegate>("PassThruWriteMsgs");
            _read = Load<PassThruReadMsgsDelegate>("PassThruReadMsgs");
            if (NativeLibrary.TryGetExport(_library, "PassThruGetLastError", out var lastError))
                _getLastError = Marshal.GetDelegateForFunctionPointer<PassThruGetLastErrorDelegate>(lastError);

            Check(_open(IntPtr.Zero, out _deviceId), "PassThruOpen");
            _deviceOpened = true;
            var flags = can29Bit ? Can29BitId : 0u;
            var connectStatus = _connect(_deviceId, _protocolId, flags, (uint)baudRate, out _channelId);
            if (automaticDiscovery && IsDiscoveryProfileRejection(connectStatus))
                throw new DiscoveryProfileRejectedException(connectStatus);
            Check(connectStatus,
                isSwCan ? "PassThruConnect(SW_ISO15765_PS)" : "PassThruConnect(ISO15765)");
            _channelConnected = true;
            if (isSwCan) SelectGmSingleWirePin();

            var mask = CreateCanIdMessage(maxId, can29Bit, 0xFFFFFFFFu);
            var pattern = CreateCanIdMessage(_responseCanId, can29Bit);
            var flowControl = CreateCanIdMessage(_requestCanId, can29Bit);
            Check(_startFilter(_channelId, FlowControlFilter, ref mask, ref pattern, ref flowControl, out var filter),
                "PassThruStartMsgFilter(FLOW_CONTROL_FILTER)");
            _filterId = filter;
            _opened = true;
            if (_memoryReadScope != null)
            {
                // Some stock GM GMLAN ECUs use service 1A/90, not UDS F190.
                // An unsupported/silent F190 may fall back to an EXACT live
                // GMLAN VIN. Never fall back after a malformed or wrong VIN.
                bool gmVinFallback;
                try
                {
                    var vinReply = Exchange([0x22, 0xF1, 0x90], 6000);
                    if (MatchesScopedMemoryVin(vinReply, _memoryReadScope.ExpectedVin))
                        gmVinFallback = false;
                    else if (IsUnsupportedUdsVinResponse(vinReply))
                        gmVinFallback = true;
                    else throw new UnauthorizedAccessException(
                        "ECU UDS VIN differs from the operator-selected memory target.");
                }
                catch (TimeoutException)
                {
                    // No positive reply. A GMLAN-only ECU may still identify
                    // itself using 1A/90; no write or unlock request is sent.
                    gmVinFallback = true;
                }
                if (gmVinFallback)
                {
                    var gmReply = Exchange([0x1A, 0x90], 6000);
                    if (!MatchesScopedGmlanVin(gmReply, _memoryReadScope.ExpectedVin))
                        throw new UnauthorizedAccessException(
                            "ECU GMLAN VIN differs from the operator-selected memory target.");
                }
                _memoryReadVinVerified = true;
            }
        }
        catch
        {
            // A failed discovery open must not hide failed native cleanup.
            if (automaticDiscovery) CloseChecked(); else Close();
            throw;
        }
    }

    /// <summary>
    /// An ECU must return exactly one 17-character VIN in DID F190.
    /// Extra bytes, truncated responses or case-changed bytes are not proof
    /// of the exact ECU identity in the operator's memory read scope.
    /// </summary>
    internal static bool MatchesScopedMemoryVin(byte[] response, string expectedVin) =>
        response.Length == 20 && expectedVin.Length == 17 &&
        response[0] == 0x62 && response[1] == 0xF1 && response[2] == 0x90 &&
        response.AsSpan(3, 17).SequenceEqual(Encoding.ASCII.GetBytes(expectedVin));

    internal static bool IsUnsupportedUdsVinResponse(byte[] reply) =>
        reply.Length == 3 && reply[0] == 0x7F && reply[1] == 0x22 &&
        reply[2] is 0x11 or 0x12 or 0x31;

    internal static bool MatchesScopedGmlanVin(byte[] reply, string expectedVin) =>
        reply.Length == 19 && expectedVin.Length == 17 &&
        reply[0] == 0x5A && reply[1] == 0x90 &&
        reply.AsSpan(2, 17).SequenceEqual(Encoding.ASCII.GetBytes(expectedVin));

    public byte[] Exchange(byte[] payload, int timeoutMs)
    {
        EnsureOpen();
        if (payload.Length is < 1 or > 4091) throw new ArgumentOutOfRangeException(nameof(payload));
        ValidateReadOnlyService(payload, allowNoResponse: false);

        return ExchangeCore(payload, timeoutMs, nativeBenchReply: false);
    }

    // Observation is deliberately restricted to the mileage audit request shapes.
    // The returned PDU is unclassified evidence, never a successful service ACK.
    internal static bool IsMileageObservationRequest(byte[] payload) =>
        payload.Length >= 2 && (payload[0] switch
        {
            0x22 => payload.Length == 3,
            0x1A => payload.Length == 2 && payload[1] == 0x90,
            0x12 => (payload.Length == 2 && payload[1] == 1) ||
                (payload.Length == 6 && payload[1] == 2),
            0x19 => (payload.Length == 3 && payload[1] == 2 && payload[2] == 0xFF) ||
                (payload.Length == 2 && payload[1] == 3) ||
                (payload.Length == 6 && payload[1] is 4 or 6),
            _ => false
        });

    internal byte[] ObserveMileageRead(byte[] payload, int timeoutMs)
    {
        EnsureOpen();
        if (!IsMileageObservationRequest(payload))
            throw new UnauthorizedAccessException("Invalid mileage observation request.");
        if (timeoutMs is < 100 or > 10000)
            throw new ArgumentOutOfRangeException(nameof(timeoutMs));
        ValidateReadOnlyService(payload, allowNoResponse: false);
        return ExchangeCore(payload, timeoutMs, nativeBenchReply: false, observation: true);
    }

    /// <summary>
    /// Explicit local J2534 console exchange. Do not apply an artificial
    /// service-level read-only list to operator-entered ECU protocol requests.
    /// Actual vendor transport, ECU SecurityAccess and OEM acknowledgements
    /// are still handled by the physical adapter and the controller.
    /// The Android network bridge continues to use the restricted Exchange().
    /// </summary>
    internal byte[] ExchangeConsole(byte[] payload, int timeoutMs)
    {
        EnsureOpen();
        if (payload.Length is < 1 or > 4091)
            throw new ArgumentOutOfRangeException(nameof(payload));
        return ExchangeCore(payload, timeoutMs, nativeBenchReply: false);
    }

    internal void SendConsoleOnly(byte[] payload)
    {
        EnsureOpen();
        if (payload.Length is < 1 or > 4091)
            throw new ArgumentOutOfRangeException(nameof(payload));
        SendCore(payload);
    }

    // Memory 0x63 replies contain no address echo: a previously queued reply
    // from the same ECU CAN ID could otherwise be assigned to a later block.
    // Also clear before VIN identity reads on the scoped channel so a stale
    // F190 response cannot authenticate an ECU that was since replaced.
    // A driver without the standard CLEAR_RX_BUFFER ioctl fails closed.
    internal static bool NeedsFreshReceiveQueue(bool nativeBenchReply, bool hasMemoryReadProfile) =>
        nativeBenchReply || hasMemoryReadProfile;

    // The future isolated bench caller uses a separate reply dialect.
    // The public network exchange above always remains read-only.
    private byte[] ExchangeCore(byte[] payload, int timeoutMs, bool nativeBenchReply, bool observation = false, bool qualifiedReply = false, Func<bool>? qualifiedBeforeSend = null, Action? qualifiedOnSend = null, bool e39CalibrationObservation = false, bool e39BootPartObservation = false, Action? ensureCurrent = null)
    {
        ensureCurrent?.Invoke();
        EnsureOpen();
        var deadline = Stopwatch.GetTimestamp() + (long)(Math.Clamp(timeoutMs, 100, 10000) / 1000.0 * Stopwatch.Frequency);
        if (qualifiedReply || observation || NeedsFreshReceiveQueue(nativeBenchReply, _memoryReadScope is not null))
            ClearNativeReceiveQueue();
        var tx = CreatePayloadMessage(_requestCanId, payload);
        var messages = new[] { tx };
        uint count = 1;
        if (qualifiedReply && (qualifiedBeforeSend is null || !qualifiedBeforeSend()))
            throw new UnauthorizedAccessException("Qualified physical context changed before send.");
        var writeTimeout = observation || qualifiedReply
            ? (int)Math.Clamp((deadline - Stopwatch.GetTimestamp()) * 1000.0 / Stopwatch.Frequency, 0, timeoutMs)
            : Math.Clamp(timeoutMs, 100, 10000);
        if (writeTimeout <= 0) throw new TimeoutException("Physical observation budget exhausted before send.");
        if (qualifiedReply) qualifiedOnSend?.Invoke();
        Check(_write!(_channelId, messages, ref count, (uint)writeTimeout), "PassThruWriteMsgs");
        if (count != 1) throw new IOException("J2534 driver did not queue the UDS request.");

        if (!observation && !qualifiedReply)
            deadline = Stopwatch.GetTimestamp() + (long)(Math.Clamp(timeoutMs, 100, 10000) / 1000.0 * Stopwatch.Frequency);
        var pendingResponses = 0;
        while (Stopwatch.GetTimestamp() < deadline)
        {
            ensureCurrent?.Invoke();
            var received = new[] { NewMessage() };
            uint receivedCount = 1;
            var remainingMs = (int)Math.Clamp((deadline - Stopwatch.GetTimestamp()) * 1000.0 / Stopwatch.Frequency, 1, 250);
            var status = _read!(_channelId, received, ref receivedCount, (uint)remainingMs);
            if (status == ErrorBufferEmpty || status == ErrorTimeout ||
                (status == StatusNoError && receivedCount == 0)) continue;
            Check(status, "PassThruReadMsgs");
            if (receivedCount == 0) continue;

            var message = received[0];
            var response = DecodeReceivedPayload(message.ProtocolId, message.RxStatus,
                message.DataSize, message.ExtraDataIndex, message.Data,
                _protocolId, _responseCanId, payload, nativeBenchReply, observation, qualifiedReply,e39CalibrationObservation,e39BootPartObservation);
            if (response is null) continue;
            if (qualifiedReply && Stopwatch.GetTimestamp() >= deadline)
                throw ClassifyExchangeDeadline(_responseCanId,timeoutMs,pendingResponses);
            if (observation) return response;
            if (response.Length >= 3 && response[0] == 0x7F && response[1] == payload[0] && response[2] == 0x78)
            {
                if (++pendingResponses > 8) throw new IOException("ECU returned too many UDS ResponsePending (0x78) replies.");
                continue;
            }
            return response;
        }

        throw ClassifyExchangeDeadline(_responseCanId, timeoutMs, pendingResponses);
    }

    // Silence can mean an optional service is absent. A pending response
    // proves an unfinished operation and must never be caught as that silence.
    internal static Exception ClassifyExchangeDeadline(int responseCanId, int timeoutMs, int pendingResponses) =>
        pendingResponses > 0
            ? new IOException($"CAN ID 0x{responseCanId:X} returned ResponsePending but no final response within {timeoutMs} ms.")
            : new TimeoutException($"No ISO15765 response from CAN ID 0x{responseCanId:X} within {timeoutMs} ms.");

    // A PassThru indication or stale response must never count as an ECU ACK.
    // This validates the standard J2534-1 receive framing, not ECU flash support.
    internal static byte[]? DecodeReceivedPayload(uint protocol, uint rxStatus,
        uint dataSize, uint extraDataIndex, byte[] data,
        uint expectedProtocol, int responseId, byte[] request, bool nativeBenchReply = false, bool observation = false, bool qualifiedReply = false, bool e39CalibrationObservation = false, bool e39BootPartObservation = false)
    {
        if (request.Length == 0 || protocol != expectedProtocol ||
            (rxStatus & (NonPayloadRxStatus | Iso15765ExtendedAddress)) != 0 ||
            dataSize < 5 || dataSize > MaxData || dataSize > data.Length ||
            ReadCanId(data) != responseId)
            return null;
        // Some vendor DLLs use zero when no extra bytes are attached.
        // Reject unexpected trailers rather than hashing or interpreting them.
        if (extraDataIndex != 0 && extraDataIndex != dataSize)
            return null;
        var response = data.AsSpan(4, checked((int)dataSize) - 4);
        if (qualifiedReply)
            return QualifiedReplyMatches(request,response) ? response.ToArray() : null;
        if (observation)
            return !nativeBenchReply && (IsMileageObservationRequest(request) ||
                (e39CalibrationObservation && NativeE39CalibrationRead.Allows(request)) ||
                (e39BootPartObservation && NativeE39BootPartRead.Allows(request))) ? response.ToArray() : null;
        if (response[0] == 0x7F)
            return response.Length == 3 && response[1] == request[0] ? response.ToArray() : null;
        if (nativeBenchReply) return NativeE39BenchReply.Matches(request, response)
            ? response.ToArray() : null;
        if (response[0] != unchecked((byte)(request[0] + 0x40))) return null;

        // Match echoed identifiers on the read services used by the bridge.
        // A response from the right CAN ID but another DID is stale.
        var echoLength = request[0] switch
        {
            0x01 or 0x06 or 0x08 or 0x09 or 0x1A => 1,
            0x02 => 2,
            0x22 => 2,
            0x12 => request.Length == 6 && request[1] == 2 ? 5 : 1,
            0x10 or 0x19 or 0x3E => 1,
            _ => 0
        };
        if (echoLength > 0 &&
            (request.Length <= echoLength || response.Length <= echoLength))
            return null;
        for (var i = 1; i <= echoLength; i++)
        {
            var expected = request[0] is 0x10 or 0x19 or 0x3E
                ? (byte)(request[i] & 0x7F) : request[i];
            if (response[i] != expected) return null;
        }
        return response.ToArray();
    }

    // Dedicated scoped transaction response matcher. Do not compare the
    // requested data bytes to a write ACK: these are NOT echoed by 3B/2E/AE.
    // Malformed or unrelated replies can never count as a confirmed operation.
    internal static bool QualifiedReplyMatches(ReadOnlySpan<byte> q,ReadOnlySpan<byte> r)
    {
        if(q.IsEmpty||r.IsEmpty)return false;
        if(r[0]==0x7F)return r.Length==3&&r[1]==q[0]&&r[2]!=0;
        return q[0] switch {
            0x22=>q.Length==3&&r.Length is >=4 and <=67&&r[0]==0x62&&r[1]==q[1]&&r[2]==q[2],
            0x3B=>q.Length is >=3 and <=66&&r.Length==2&&r[0]==0x7B&&r[1]==q[1],
            0x2E=>q.Length is >=4 and <=67&&r.Length==3&&r[0]==0x6E&&r[1]==q[1]&&r[2]==q[2],
            0xAE=>q.Length is >=2 and <=7&&r.Length==2&&r[0]==0xEE&&r[1]==q[1],
            0x20=>q.Length==1&&r.Length==1&&r[0]==0x60,
            _=>false
        };
    }

    /// <summary>
    /// Physical, read-only GM CAN identity: GMLAN service 1A rather than
    /// standard UDS 22. This does not open any programming privilege.
    /// </summary>
    public NativeGmlanIdentification.Identity ReadGmlanIdentification()
    {
        EnsureOpen();
        return NativeGmlanIdentification.Read(
            did => Exchange(NativeGmlanIdentification.BuildRequest(did), 1500),
            physicalRead: true);
    }

    internal NativeGmlanIdentification.Identity ReadFreshGmlanIdentityForFlexFuel()
        =>ReadFreshGmlanIdentityForFlexFuel(CancellationToken.None);

    internal NativeGmlanIdentification.Identity ReadFreshGmlanIdentityForFlexFuel(CancellationToken cancel)
    {
        EnsureOpen();
        if (_requestCanId != 0x7E0 || _responseCanId != 0x7E8 || _protocolNumber != 33)
            throw new UnauthorizedAccessException("Incorrect ECM route.");
        return NativeGmlanIdentification.Read(did => {
            cancel.ThrowIfCancellationRequested();
            ClearNativeReceiveQueue();
            cancel.ThrowIfCancellationRequested();
            return Exchange(NativeGmlanIdentification.BuildRequest(did), 1500);
        }, physicalRead: true);
    }

    internal bool IsE39CalibrationReadRoute =>
        IsE39ReferenceReadRoute(_requestCanId,_responseCanId,_protocolNumber,_can29Bit);

    internal static bool IsE39ReferenceReadRoute(int requestCanId,int responseCanId,
        int protocolNumber,bool can29Bit) =>
        !can29Bit && requestCanId==0x7E0 && responseCanId==0x7E8 && protocolNumber==33;

    // Server-side identity check as well as Android's independent before/after
    // passes. No session/security transition, generic memory reader or retry.
    internal byte[] ObserveE39CalibrationRead(byte[] request,string expectedVin,int timeoutMs,
        CancellationToken cancel=default) =>
        ObserveE39ReferenceRead(request,expectedVin,timeoutMs,cancel,bootPart:false);

    internal byte[] ObserveE39BootPartRead(string expectedVin,int timeoutMs,CancellationToken cancel=default) =>
        ObserveE39ReferenceRead(NativeE39BootPartRead.Request(),expectedVin,timeoutMs,cancel,bootPart:true);

    private byte[] ObserveE39ReferenceRead(byte[] request,string expectedVin,int timeoutMs,
        CancellationToken cancel,bool bootPart)
    {
        EnsureOpen();
        if (!IsE39CalibrationReadRoute ||
            !(bootPart?NativeE39BootPartRead.Allows(request):NativeE39CalibrationRead.Allows(request)) ||
            !System.Text.RegularExpressions.Regex.IsMatch(expectedVin,@"\A[A-HJ-NPR-Z0-9]{17}\z",
                System.Text.RegularExpressions.RegexOptions.CultureInvariant))
            throw new UnauthorizedAccessException("Invalid E39 reference read scope.");
        if(timeoutMs is <100 or >10000) throw new ArgumentOutOfRangeException(nameof(timeoutMs));
        var deadline=Stopwatch.GetTimestamp()+(long)(timeoutMs/1000.0*Stopwatch.Frequency);
        var identity=ReadFreshGmlanIdentityForFlexFuel(cancel);
        if(!identity.PhysicalRead || identity.Vin!=expectedVin ||
            identity.OperatingSystemId!=NativeFlexFuelVatProbe.ReferenceOs)
            throw new UnauthorizedAccessException("E39 reference read identity mismatch.");
        cancel.ThrowIfCancellationRequested();
        var remaining=(int)Math.Clamp((deadline-Stopwatch.GetTimestamp())*1000.0/Stopwatch.Frequency,0,timeoutMs);
        if(remaining<100) throw new TimeoutException("E39 reference read budget exhausted.");
        return ExchangeCore(request,remaining,nativeBenchReply:false,observation:true,
            e39CalibrationObservation:!bootPart,e39BootPartObservation:bootPart);
    }

    internal byte[] ObserveFlexFuelVatCandidate(byte[] request)
    {
        EnsureOpen();
        if (_requestCanId != 0x7E0 || _responseCanId != 0x7E8 || !NativeFlexFuelVatProbe.Allows(request))
            throw new UnauthorizedAccessException("Invalid FlexFuel candidate read scope.");
        return ObserveMileageRead(request, 5000);
    }

    public object ReadCalibrationIdentification()
    {
        EnsureOpen();
        IReadOnlyList<string> Read(byte pid)
        {
            try
            {
                return DecodeIdentityRecords(pid, Exchange(new byte[] { 0x09, pid }, 1500));
            }
            catch (TimeoutException)
            {
                // Optional information types may receive no reply.
                return Array.Empty<string>();
            }
        }

        var vin = Read(0x02).SingleOrDefault();
        var calibrationIds = Read(0x04);
        var cvns = Read(0x06);
        var ecuNames = Read(0x0A);
        if (vin == null && calibrationIds.Count + cvns.Count + ecuNames.Count == 0)
            throw new IOException("The selected ECU supplied no Mode 09 identity records.");
        return new { vin, calibrationIds, cvns, ecuNames,
            responseCanId = _responseCanId.ToString(_can29Bit ? "X8" : "X3") };
    }

    internal static IReadOnlyList<string> DecodeIdentityRecords(byte pid, byte[] reply)
    {
        int width = pid switch { 0x02 => 17, 0x04 => 16, 0x06 => 4, 0x0A => 20,
            _ => throw new ArgumentOutOfRangeException(nameof(pid)) };
        if (reply.Length == 3 && reply[0] == 0x7F && reply[1] == 0x09)
        {
            if (reply[2] is 0x11 or 0x12 or 0x31) return Array.Empty<string>();
            throw new IOException($"Mode 09 identity temporarily refused or failed (NRC 0x{reply[2]:X2}).");
        }
        if (reply.Length < 3 || reply[0] != 0x49 || reply[1] != pid ||
            reply.Length != 3 + reply[2] * width || (pid == 2 && reply[2] != 1))
            throw new InvalidDataException("Malformed Mode 09 identity response.");

        var records = new List<string>();
        for (int i = 3; i < reply.Length; i += width)
        {
            var field = reply.AsSpan(i, width);
            if (pid == 0x06)
            {
                records.Add(Convert.ToHexString(field));
                continue;
            }

            // ECU names and CAL IDs can have space or NUL padding at either end.
            var text = Encoding.Latin1.GetString(field).Trim(' ', '\0');
            if (text.Any(c => c < ' ' || c > '~') ||
                (pid == 2 && (text.Length != 17 || text.Any(c =>
                    !(c is >= '0' and <= '9' or >= 'A' and <= 'Z') || c is 'I' or 'O' or 'Q'))))
                throw new InvalidDataException("Invalid ECU identity text.");
            if (text.Length != 0) records.Add(text);
        }
        return records;
    }

    /// <summary>Confirm an explicitly addressed standard OBD CAN profile using
    /// a fresh, correlated read-only Mode 01 PID 00 response. An open driver
    /// channel, timeout or negative response alone is not physical evidence.
    /// </summary>
    internal byte[]? ConfirmStandardObdProfile(int timeoutMs, Action? ensureCurrent = null)
    {
        ensureCurrent?.Invoke();
        EnsureOpen();
        if (!IsStandardObdReadEnabled || _memoryReadScope is not null)
            throw new InvalidOperationException("Automatic detection requires a standard physical OBD address pair.");
        ClearNativeReceiveQueue();
        try
        {
            var reply = ExchangeCore(
                [0x01, 0x00], timeoutMs, nativeBenchReply: false, ensureCurrent: ensureCurrent);
            return IsStandardObdProfileReply(reply) ? reply : null;
        }
        catch (TimeoutException) { return null; }
    }

    internal static bool IsStandardObdProfileReply(ReadOnlySpan<byte> reply) =>
        reply.Length == 6 && reply[0] == 0x41 && reply[1] == 0x00;

    /// <summary>Explicit emissions DTC reset only; no UDS clear or flash.</summary>
    internal void ClearStandardObdDtcs(bool locallyEnabled)
    {
        EnsureOpen();
        if (!locallyEnabled || !IsPrimaryStandardObdChannel)
            throw new UnauthorizedAccessException("Standard OBD clear is not enabled for this physical channel.");
        // No guessed engine state. Require actual zero-speed and zero-RPM
        // positive Mode 01 responses just before the irreversible reset.
        ClearNativeReceiveQueue();
        byte[] speed = Exchange([0x01,0x0D], 1800);
        ClearNativeReceiveQueue();
        byte[] rpm = Exchange([0x01,0x0C], 1800);
        if (!StandardObdPhysicalPolicy.CanClear(locallyEnabled, IsPrimaryStandardObdChannel, speed, rpm))
            throw new InvalidOperationException("Stop the vehicle and engine before an emissions diagnostic reset.");
        ClearNativeReceiveQueue();
        var ack = ExchangeCore([0x04], 2500, nativeBenchReply: false);
        if (!StandardObdPhysicalPolicy.IsClearAcknowledged(ack))
            throw new IOException("Standard OBD clear not confirmed by exact positive Mode 04 response.");
    }

    /// <summary>Explicit local Mode 02 campaign on an already opened physical
    /// standard OBD channel. The generic bridge and console policies remain
    /// unchanged. Flush stale responses before each correlated exchange.</summary>
    internal ObdJ1979FreezeCampaign.Result RunStandardFreezeCampaign(
        ObdJ1979FreezeCampaign.Plan requested, Action requireCurrent)
    {
        EnsureOpen();
        if (!IsStandardObdReadEnabled || _memoryReadScope is not null)
            throw new InvalidOperationException("A dedicated physical OBD channel is required.");
        var plan = requested.Validate();
        return ObdJ1979FreezeCampaign.Run(plan, (request, timeout) =>
        {
            if (!ObdJ1979FreezeCampaign.Allows(request, plan.Frames))
                throw new InvalidOperationException("Request outside selected freeze frames.");
            requireCurrent();
            ClearNativeReceiveQueue();
            requireCurrent();
            return ExchangeCore(request, timeout, nativeBenchReply: false);
        }, requireCurrent);
    }

    /// <summary>Local, separately authorized Mode 04 recipe, not the
    /// network bridge's ordinary reset endpoint.</summary>
    internal ObdJ1979ClearRecipe.Result RunStandardClearRecipe(string expectedVin,
        bool warningAcknowledged, bool confirmedYes, Action requireCurrent, Action<ObdJ1979ClearRecipe.Result> saveBaseline)
    {
        EnsureOpen();
        return ObdJ1979ClearRecipe.Run(expectedVin, IsPrimaryStandardObdChannel,
            warningAcknowledged, confirmedYes, requireCurrent,
            (request, timeout) =>
            {
                ClearNativeReceiveQueue();
                requireCurrent();
                return Exchange(request, timeout);
            },
            () =>
            {
                ClearNativeReceiveQueue();
                requireCurrent();
                return ExchangeCore([0x04], 2500, nativeBenchReply: false);
            },saveBaseline);
    }

    /// <summary>Dedicated local EVAP test only. Never reachable from the
    /// generic read or network bridge exchange methods.</summary>
    internal ObdJ1979EvapTest.Result RunStandardEvapTest(string expectedVin,
        bool warningAcknowledged, bool confirmedYes, Action requireCurrent)
    {
        EnsureOpen();
        return ObdJ1979EvapTest.Run(expectedVin, IsPrimaryStandardObdChannel,
            warningAcknowledged, confirmedYes, requireCurrent,
            (request, timeout) =>
            {
                ClearNativeReceiveQueue();
                requireCurrent();
                return Exchange(request, timeout);
            },
            () =>
            {
                ClearNativeReceiveQueue();
                requireCurrent();
                return ExchangeCore([0x08, 0x01], 2500, nativeBenchReply: false);
            });
    }

    internal static bool IsAllowedSendOnlyPayload(byte[] payload) =>
        payload is { Length: 2 } && payload[0] == 0x3E && payload[1] == 0x80;

    public void SendOnly(byte[] payload)
    {
        if (!IsAllowedSendOnlyPayload(payload))
            throw new UnauthorizedAccessException(
                "J2534 send-only is reserved for suppressed TesterPresent (3E 80).");
        EnsureOpen();
        SendCore(payload);
    }

    private void SendCore(byte[] payload)
    {
        EnsureOpen();
        var messages = new[] { CreatePayloadMessage(_requestCanId, payload) };
        uint count = 1;
        Check(_write!(_channelId, messages, ref count, 1000), "PassThruWriteMsgs");
        if (count != 1) throw new IOException("J2534 driver did not queue the UDS message.");
    }

    // Check diagnostic wire shape before an untrusted console payload reaches
    // the physical J2534 driver. 0x22 is deliberately limited to one DID:
    // response matching presently validates only that DID. 0x19 must contain
    // at least its read-DTC subfunction.
    internal static bool IsWellFormedReadOnlyDiagnosticPayload(byte[] payload) =>
        payload.Length >= 2 && (payload[0] switch
        {
            0x22 => payload.Length == 3,
            // ReadDTCInformation 01/02 require a status mask; 0A does not.
            // Reject unknown or truncated subfunctions in the C1 console.
            0x19 => payload[1] switch
            {
                0x01 or 0x02 => payload.Length == 3,
                0x0A => payload.Length == 2,
                _ => false
            },
            _ => false
        });

    private void ValidateReadOnlyService(byte[] payload, bool allowNoResponse)
    {
        var service = payload[0];
        if (!allowNoResponse && IsStandardObdReadEnabled && StandardObdPhysicalPolicy.AllowsRead(payload)) return;
        if (!allowNoResponse && payload.Length == 2 && service == 0x09 &&
            payload[1] is 0x02 or 0x04 or 0x06 or 0x0A) return;
        if (!allowNoResponse && payload.Length == 2 && service == 0x1A &&
            payload[1] is 0x90 or 0xC1 or 0xC9) return;
        // GMW3110 failure-record inventory and a single identified record.
        // UDS snapshot inventory and explicit snapshot/extended record reads.
        if (!allowNoResponse && payload.Length >= 2 &&
            ((payload[0] == 0x12 && ((payload[1] == 1 && payload.Length == 2) ||
                (payload[1] == 2 && payload.Length == 6))) ||
             (payload[0] == 0x19 && ((payload[1] == 3 && payload.Length == 2) ||
                (payload[1] is 4 or 6 && payload.Length == 6))))) return;
        if (IsWellFormedReadOnlyDiagnosticPayload(payload)) return;
        if (service == 0x3E && payload.Length == 2 && payload[1] is 0x00 or 0x80) return;
        if (!allowNoResponse && _memoryReadVinVerified && _memoryReadScope != null)
        {
            if (service == 0x23 && _memoryReadScope.AllowsReadMemory(payload)) return;
            if (service == 0x10 && _memoryReadScope.AllowsSessionControl(payload)) return;
        }
        throw new UnauthorizedAccessException(
            $"PC bridge denied UDS service 0x{service:X2}: " +
            "writes and security access are permanently blocked; memory reads require " +
            "the operator's approved address range, channel and matching live VIN.");
    }

    private PassThruMsg CreatePayloadMessage(int canId, byte[] payload)
    {
        var message = CreateCanIdMessage(canId, _can29Bit);
        Buffer.BlockCopy(payload, 0, message.Data, 4, payload.Length);
        message.DataSize = (uint)(4 + payload.Length);
        message.TxFlags |= Iso15765FramePad;
        return message;
    }

    private PassThruMsg CreateCanIdMessage(int canId, bool can29Bit, uint mask = 0)
    {
        var data = new byte[MaxData];
        var id = (uint)canId;
        data[0] = (byte)(id >> 24);
        data[1] = (byte)(id >> 16);
        data[2] = (byte)(id >> 8);
        data[3] = (byte)id;
        if (mask != 0)
        {
            data[0] = 0xFF; data[1] = 0xFF; data[2] = 0xFF; data[3] = 0xFF;
        }
        return new PassThruMsg
        {
            ProtocolId = _protocolId,
            TxFlags = can29Bit ? Can29BitId : 0u,
            DataSize = 4,
            Data = data
        };
    }

    private PassThruMsg NewMessage() => new()
    {
        ProtocolId = _protocolId,
        Data = new byte[MaxData]
    };

    private static int ReadCanId(byte[] data) =>
        (int)(((uint)data[0] << 24) | ((uint)data[1] << 16) | ((uint)data[2] << 8) | data[3]);

    private T Load<T>(string export) where T : Delegate =>
        Marshal.GetDelegateForFunctionPointer<T>(NativeLibrary.GetExport(_library, export));

    private void EnsureOpen()
    {
        if (!_opened) throw new InvalidOperationException("J2534 channel is not open. Connect the PC bridge first.");
    }

    private void Check(uint status, string operation)
    {
        if (status == StatusNoError) return;
        var detail = new StringBuilder(256);
        try { _getLastError?.Invoke(detail); } catch { }
        var text = detail.ToString();
        throw new IOException($"{operation} failed with J2534 status 0x{status:X8}" +
            (string.IsNullOrWhiteSpace(text) ? "." : $": {text}"));
    }

    // Always retire local ownership, including when a vendor reports a
    // cleanup failure. Preserve the existing best-effort Dispose contract for
    // unrelated consumers; receipt-producing diagnostics use CloseChecked.
    private Exception? CloseCore()
    {
        Exception? failure=null;
        void Attempt(Func<uint> close,string operation)
        {
            try { Check(close(),operation); }
            catch(Exception error) { failure??=error; }
        }
        if (_channelConnected)
        {
            if (_filterId.HasValue)
                Attempt(()=>_stopFilter?.Invoke(_channelId,_filterId.Value)??uint.MaxValue,"PassThruStopMsgFilter");
            Attempt(()=>_disconnect?.Invoke(_channelId)??uint.MaxValue,"PassThruDisconnect");
        }
        if (_deviceOpened)
            Attempt(()=>_close?.Invoke(_deviceId)??uint.MaxValue,"PassThruClose");
        _filterId = null;
        _channelId = 0;
        _deviceId = 0;
        _deviceOpened = false;
        _channelConnected = false;
        _opened = false;
        _memoryReadVinVerified = false;
        _automaticDiscoveryReply = null;
        if (_library != IntPtr.Zero)
        {
            try { NativeLibrary.Free(_library); }
            catch(Exception error){failure??=error;}
            _library = IntPtr.Zero;
        }
        _open = null; _close = null; _connect = null; _disconnect = null;
        _startFilter = null; _stopFilter = null; _write = null; _read = null; _getLastError = null;
        return failure;
    }
    public void Close()=>_ = CloseCore();
    internal void CloseChecked()
    {
        var failure=CloseCore();
        if(failure is not null)throw new IOException("J2534 channel cleanup failed.",failure);
    }

    public void Dispose() => Close();
}
