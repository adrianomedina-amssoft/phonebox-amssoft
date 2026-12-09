#if WINDOWS
using System.Runtime.InteropServices;

namespace PhoneBox.Agent;

internal sealed class WindowsCpuUtility : IDisposable
{
    private const uint FormatDouble = 0x200;
    private readonly IntPtr _query;
    private readonly IntPtr _counter;
    private bool _primed;

    public WindowsCpuUtility()
    {
        if (PdhOpenQueryW(null, IntPtr.Zero, out var query) != 0) return;
        _query = query;
        // Processor Utility includes frequency changes and matches the Windows 11 23H2 Task Manager.
        if (PdhAddEnglishCounterW(query, @"\Processor Information(_Total)\% Processor Utility",
                IntPtr.Zero, out var counter) != 0) return;
        _counter = counter;
        _primed = PdhCollectQueryData(query) == 0;
    }

    public double? Sample()
    {
        if (_counter == IntPtr.Zero || PdhCollectQueryData(_query) != 0) return null;
        var primed = _primed;
        _primed = true;
        if (!primed || PdhGetFormattedCounterValue(_counter, FormatDouble, IntPtr.Zero, out var sample) != 0
            || sample.Status > 1 || !double.IsFinite(sample.Value))
            return null;
        return Math.Clamp(sample.Value, 0, 100);
    }

    public void Dispose()
    {
        if (_query != IntPtr.Zero) PdhCloseQuery(_query);
    }

    [StructLayout(LayoutKind.Explicit)]
    private struct FormattedCounter
    {
        [FieldOffset(0)] public uint Status;
        [FieldOffset(8)] public double Value;
    }

    [DllImport("pdh.dll", CharSet = CharSet.Unicode)]
    private static extern uint PdhOpenQueryW(string? source, IntPtr user, out IntPtr query);

    [DllImport("pdh.dll", CharSet = CharSet.Unicode)]
    private static extern uint PdhAddEnglishCounterW(IntPtr query, string path, IntPtr user, out IntPtr counter);

    [DllImport("pdh.dll")]
    private static extern uint PdhCollectQueryData(IntPtr query);

    [DllImport("pdh.dll")]
    private static extern uint PdhGetFormattedCounterValue(IntPtr counter, uint format, IntPtr type, out FormattedCounter value);

    [DllImport("pdh.dll")]
    private static extern uint PdhCloseQuery(IntPtr query);
}
#endif
