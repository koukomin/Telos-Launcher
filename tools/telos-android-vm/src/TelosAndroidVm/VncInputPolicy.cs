using System.Buffers;
using System.Text;

namespace Telos.AndroidVm;

/// <summary>UI-thread key ownership: releases never remap modifiers or move to another RFB session.</summary>
internal sealed class VncPressedKeys<TKey> where TKey : notnull
{
    private object? _session;
    private readonly Dictionary<TKey, uint> _pressed = new();
    private readonly List<TKey> _order = new();

    public void Synchronize(object? session)
    {
        if (ReferenceEquals(_session, session)) return;
        _pressed.Clear();
        _order.Clear();
        _session = session;
    }

    public uint Press(object? session, TKey key, uint mapped)
    {
        Synchronize(session);
        if (session == null) return 0;
        if (_pressed.TryGetValue(key, out uint original)) return original;
        if (mapped != 0)
        {
            _pressed.Add(key, mapped);
            _order.Add(key);
        }
        return mapped;
    }

    public uint Release(object? session, TKey key)
    {
        Synchronize(session);
        if (session == null || !_pressed.Remove(key, out uint original)) return 0;
        _order.Remove(key);
        return original;
    }

    public uint[] Drain(object? session)
    {
        Synchronize(session);
        // Release most recently pressed first, notably non-modifiers before
        // the modifier that generated their original keysym.
        var symbols = _order.AsEnumerable().Reverse().Select(key => _pressed[key]).ToArray();
        _pressed.Clear();
        _order.Clear();
        return symbols;
    }
}

internal static class VncTextKeysyms
{
    /// <summary>
    /// Validate the complete text before sending any key. RFB Unicode keysyms
    /// encode Unicode scalars, never UTF-16 surrogate halves. This is not a
    /// guarantee that the guest's keyboard layout or IME accepts a character.
    /// </summary>
    public static IReadOnlyList<uint> Encode(string text)
    {
        var result = new List<uint>();
        var remaining = text.AsSpan();
        while (!remaining.IsEmpty)
        {
            if (Rune.DecodeFromUtf16(remaining, out Rune rune, out int consumed) != OperationStatus.Done)
                throw new ArgumentException("Text contains an invalid Unicode scalar.", nameof(text));
            remaining = remaining[consumed..];
            int value = rune.Value;
            if (value == '\r')
            {
                if (!remaining.IsEmpty && remaining[0] == '\n') remaining = remaining[1..];
                result.Add(0xFF0D);
            }
            else if (value == '\n') result.Add(0xFF0D);
            else if (value == '\t') result.Add(0xFF09);
            else if (Rune.IsControl(rune))
                throw new ArgumentException("Text contains an unsupported control character.", nameof(text));
            else if (value is >= 0x20 and <= 0x7e or >= 0xa0 and <= 0xff)
                result.Add((uint)value);
            else result.Add(0x01000000u | (uint)value);
        }
        return result;
    }
}
