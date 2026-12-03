using System.Text;

namespace CamaroDiagConnectors.Windows;

/// <summary>
/// Native replacement for the historical Python ASCII USB discovery client.
/// This only identifies isolated prototype firmware; it never sends ECU,
/// memory, CAN or update commands and never falls back to a different mode.
/// </summary>
internal sealed class AsciiDiscovery(Stream stream, Func<long>? clockMs = null)
{
    private readonly Func<long> now = clockMs ?? (() => Environment.TickCount64);
    private const int BudgetMs = 2000;
    private const int MaxReply = 256;

    private static readonly string[] Names = ["PING", "CAPS", "STATUS"];
    private static readonly string[] Expected =
    [
        "PONG CamaroDiagConnectors 0.1.0",
        "CAPS hs_can=disabled sw_can=disabled eeprom_read=disabled eeprom_write=disabled ecu_flash=disabled j2534=disabled",
        "STATUS mode=prototype write=disabled"
    ];

    private int Remaining(long start)
    {
        long elapsed = now() - start;
        if (elapsed < 0 || elapsed >= BudgetMs)
            throw new TimeoutException("ASCII discovery response deadline exceeded");
        return BudgetMs - (int)elapsed;
    }

    internal string Execute(string command)
    {
        int index = Array.IndexOf(Names, command);
        if (index < 0) throw new ArgumentException("Only PING/CAPS/STATUS discovery is permitted.", nameof(command));
        if (!stream.CanRead || !stream.CanWrite)
            throw new IOException("Read-only prototype serial transport is unavailable");

        int savedRead = stream.CanTimeout ? stream.ReadTimeout : 0;
        int savedWrite = stream.CanTimeout ? stream.WriteTimeout : 0;
        try
        {
            long started = now();
            if (stream.CanTimeout) stream.WriteTimeout = Remaining(started);
            byte[] request = Encoding.ASCII.GetBytes(command + "\n");
            stream.Write(request);
            stream.Flush();
            Remaining(started);

            var reply = new byte[MaxReply];
            int received = 0;
            while (received < reply.Length)
            {
                if (stream.CanTimeout) stream.ReadTimeout = Remaining(started);
                int read;
                try { read = stream.Read(reply.AsSpan(received, 1)); }
                catch (TimeoutException) when (stream.CanTimeout)
                {
                    Remaining(started);
                    continue; // local serial timeout is not a new budget
                }
                Remaining(started);
                if (read == 0 && stream.CanTimeout) continue;
                if (read != 1) throw new IOException("Missing or malformed discovery reply");
                received++;
                if (reply[received - 1] == '\n') break;
            }

            if (received == 0 || reply[received - 1] != '\n')
                throw new IOException("Missing or oversized complete ASCII discovery line");
            int length = received - 1;
            if (length > 0 && reply[length - 1] == '\r') length--;
            if (length == 0) throw new IOException("Empty ASCII discovery response");
            for (int i = 0; i < length; ++i)
                if (reply[i] < 32 || reply[i] > 126)
                    throw new IOException("Non-ASCII/control byte in discovery response");

            var response = Encoding.ASCII.GetString(reply, 0, length);
            if (response != Expected[index])
                throw new IOException("Unrecognized prototype identity, capability or write state");
            Remaining(started);
            return response;
        }
        finally
        {
            if (stream.CanTimeout)
            {
                stream.ReadTimeout = savedRead;
                stream.WriteTimeout = savedWrite;
            }
        }
    }

    internal string[] Verify()
    {
        var ping = Execute("PING");
        var caps = Execute("CAPS");
        var status = Execute("STATUS");
        return [ping, caps, status];
    }
}
