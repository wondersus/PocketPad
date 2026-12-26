package main

import "encoding/binary"

// XUSB_REPORT in ViGEm/Common.h, in the native Windows field order.
type xusbReport struct {
	buttons        uint16
	lt, rt         byte
	lx, ly, rx, ry int16
}

func xusbAxis(value byte, invert bool) int16 {
	// Each half of the travel has a different number of steps. Keep 128
	// exactly centered and invert before scaling to avoid negating -32768.
	v, span := int(value)-128, 128
	if v > 0 {
		span = 127
	}
	if invert {
		v = -v
	}
	if v < 0 {
		return int16(v * 32768 / span)
	}
	return int16(v * 32767 / span)
}

func mapXUSB(raw [9]byte) xusbReport {
	// GamepadState.writeReport uses the original button indices. L2/R2
	// bits only mirror a threshold, so keep the full analog values instead.
	masks := [...]uint16{
		0x1000, 0x2000, 0x4000, 0x8000, // A, B, X, Y
		0x0100, 0x0200, 0, 0, // LB, RB, LT, RT
		0x0020, 0x0010, 0x0040, 0x0080, 0x0400, // Back, Start, LS, RS, Guide
	}
	hat := [16]uint16{1, 9, 8, 10, 2, 6, 4, 5} // clockwise from up, 8..15 neutral
	buttons := hat[raw[2]&15]
	pressed := binary.LittleEndian.Uint16(raw[:2])
	for i, mask := range masks {
		if pressed&(1<<i) != 0 {
			buttons |= mask
		}
	}
	return xusbReport{
		buttons: buttons,
		lt:      raw[7],
		rt:      raw[8],
		lx:      xusbAxis(raw[3], false),
		ly:      xusbAxis(raw[4], true),
		rx:      xusbAxis(raw[5], false),
		ry:      xusbAxis(raw[6], true),
	}
}
