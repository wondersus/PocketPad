package main

import (
	"encoding/binary"
	"testing"
	"unsafe"
)

func TestXUSBReportLayoutAndNeutral(t *testing.T) {
	r := mapXUSB([9]byte{0, 0, 8, 128, 128, 128, 128})
	if r != (xusbReport{}) {
		t.Fatalf("neutral report: %+v", r)
	}
	if unsafe.Sizeof(r) != 12 || unsafe.Offsetof(r.lt) != 2 || unsafe.Offsetof(r.rt) != 3 ||
		unsafe.Offsetof(r.lx) != 4 || unsafe.Offsetof(r.ly) != 6 ||
		unsafe.Offsetof(r.rx) != 8 || unsafe.Offsetof(r.ry) != 10 {
		t.Fatal("unexpected XUSB_REPORT ABI")
	}
}

func TestXUSBButtons(t *testing.T) {
	want := [16]uint16{
		0x1000, 0x2000, 0x4000, 0x8000, 0x100, 0x200, 0, 0,
		0x20, 0x10, 0x40, 0x80, 0x400, 0, 0, 0,
	}
	for i, mask := range want {
		raw := [9]byte{0, 0, 8, 128, 128, 128, 128}
		binary.LittleEndian.PutUint16(raw[:2], 1<<i)
		if got := mapXUSB(raw); got != (xusbReport{buttons: mask}) {
			t.Errorf("button %d: got %+v, want mask %#x", i, got, mask)
		}
	}
}

func TestXUSBHatWithHeldButtons(t *testing.T) {
	for i, mask := range [16]uint16{1, 1 | 8, 8, 8 | 2, 2, 2 | 4, 4, 4 | 1} {
		raw := [9]byte{0x11, 0x12, 0xf0 | byte(i)}
		if got := mapXUSB(raw).buttons; got != 0x1510|mask {
			t.Errorf("direction %d: got %#x, want %#x", i, got, 0x1510|mask)
		}
	}
}

func TestXUSBIndependentAnalogInputs(t *testing.T) {
	raw := [9]byte{0xc0, 0, 8, 0, 0, 255, 255, 67, 182}
	want := xusbReport{lt: 67, rt: 182, lx: -32768, ly: 32767, rx: 32767, ry: -32768}
	if got := mapXUSB(raw); got != want {
		t.Fatalf("full travel: got %+v, want %+v", got, want)
	}
	for i := 0; i <= 255; i++ {
		raw[0], raw[7], raw[8] = 0, byte(i), byte(255-i)
		if r := mapXUSB(raw); r.lt != raw[7] || r.rt != raw[8] {
			t.Fatalf("trigger value lost: %+v", r)
		}
	}
}

func TestXUSBAxesAreMonotonic(t *testing.T) {
	for i := 1; i <= 255; i++ {
		a, b := byte(i-1), byte(i)
		if xusbAxis(a, false) >= xusbAxis(b, false) || xusbAxis(a, true) <= xusbAxis(b, true) {
			t.Errorf("axis discontinuity between %d and %d", a, b)
		}
	}
}
