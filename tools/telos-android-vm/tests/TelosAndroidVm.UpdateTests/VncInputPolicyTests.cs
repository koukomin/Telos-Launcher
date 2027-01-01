using Telos.AndroidVm;

internal static class VncInputPolicyTests
{
    internal static Task PhysicalKeys()
    {
        var keys = new VncPressedKeys<int>();
        var first = new object();
        var next = new object();
        const uint shift = 0xffe1;
        Check(keys.Press(first, 1, shift) == shift, "shift press");
        Check(keys.Press(first, 2, 'A') == 'A', "shifted key");
        Check(keys.Release(first, 1) == shift, "shift release");
        Check(keys.Press(first, 2, 'a') == 'A', "repeat retains original symbol");
        Check(keys.Release(first, 2) == 'A', "release keeps original symbol");
        Check(keys.Release(first, 99) == 0, "never release a key not sent down");
        Check(keys.Press(first, 3, 0) == 0 && keys.Release(first, 3) == 0, "unmapped keys ignored");
        keys.Press(first, 1, shift);
        keys.Press(first, 2, 'B');
        Check(keys.Drain(first).SequenceEqual(new uint[] {'B', shift}), "focus drain reverse press order");
        Check(keys.Drain(first).Length == 0, "focus drain only once");
        keys.Press(first, 1, shift);
        keys.Press(first, 2, 'C');
        keys.Synchronize(next);
        Check(keys.Release(next, 2) == 0 && keys.Drain(next).Length == 0, "replacement receives no stale release");
        keys.Press(next, 2, 'c');
        keys.Synchronize(null);
        Check(keys.Release(next, 2) == 0, "disconnect clears presses");
        Check(keys.Press(null, 2, 'A') == 0, "no session no press");
        return Task.CompletedTask;
    }

    internal static Task TextScalars()
    {
        Check(VncTextKeysyms.Encode("a\r\nb\rc\n\t").SequenceEqual(new uint[]
        {'a', 0xff0d, 'b', 0xff0d, 'c', 0xff0d, 0xff09}), "one Enter per CRLF, standalone lines and tabs");
        Check(VncTextKeysyms.Encode("Άςé😀").SequenceEqual(new uint[]
        {0x01000386, 0x010003c2, 0xe9, 0x0101f600}), "Greek, Latin-1, and supplementary scalar encoding");
        Check(VncTextKeysyms.Encode("").Count == 0, "empty text");
        ExpectInvalid("first\0second");
        ExpectInvalid("first\u0085second");
        ExpectInvalid("first\ud800second");
        return Task.CompletedTask;
    }

    private static void ExpectInvalid(string value)
    {
        try { VncTextKeysyms.Encode(value); }
        catch (ArgumentException) { return; }
        throw new Exception("Invalid control or scalar accepted");
    }

    private static void Check(bool condition, string name)
    {
        if (!condition) throw new Exception(name);
    }
}
