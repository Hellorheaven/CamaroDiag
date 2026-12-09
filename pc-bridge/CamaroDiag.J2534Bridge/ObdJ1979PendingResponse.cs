namespace CamaroDiag.J2534Bridge;

/// <summary>
/// SAE J1979 read-only application receipt for one already selected ISO-TP
/// physical ECU. A bounded NRC 0x78 is never interpreted as an availability
/// bitmap and never causes a second request transmission.
/// </summary>
internal static class ObdJ1979PendingResponse
{
    private const int MaxPending = 8;

    internal static async Task<byte[]> ReceiveFinalAsync(
        IsoTpCanFdSession.ICanLink link, IsoTpCanFdSession.Settings settings,
        byte service, Func<TimeSpan> remaining, CancellationToken token)
    {
        ArgumentNullException.ThrowIfNull(link);
        ArgumentNullException.ThrowIfNull(remaining);
        // Mode 08 *inventory* requests are read-only; the discovery codec
        // separately restricts them to PID support pages. This receiver never
        // sends or retries a request, and must accept their pending replies.
        if (service is not (0x01 or 0x02 or 0x06 or 0x08 or 0x09))
            throw new ArgumentException("Only supported J1979 01/02/06/08/09 receive services are allowed.", nameof(service));

        for (var pending = 0; pending <= MaxPending; pending++)
        {
            token.ThrowIfCancellationRequested();
            var budget = remaining();
            if (budget <= TimeSpan.Zero)
                throw new TimeoutException("SAE J1979 response deadline exhausted.");

            var response = await IsoTpCanFdSession.ReceiveAsync(
                link, settings, budget, token);
            token.ThrowIfCancellationRequested();
            if (remaining() <= TimeSpan.Zero)
                throw new TimeoutException("SAE J1979 response arrived after deadline.");

            // ResponsePending belongs to the requested service only, and has
            // exactly three application bytes. No request retry is performed.
            if (response.Length == 3 && response[0] == 0x7F &&
                response[1] == service && response[2] == 0x78)
            {
                if (pending == MaxPending)
                    throw new InvalidDataException("Excessive SAE J1979 pending responses.");
                continue;
            }

            return response;
        }

        throw new InvalidDataException("Unbounded SAE J1979 pending response.");
    }
}
