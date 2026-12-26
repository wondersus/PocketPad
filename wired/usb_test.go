package main

import (
	"context"
	"io"
	"os"
	"testing"
	"time"
)

// Run with the Android UsbTransportTest. No virtual-device driver is needed.
func TestUSBDevice(t *testing.T) {
	if os.Getenv("POCKETPAD_TEST_USB") != "1" {
		t.Skip("needs attached USB test device")
	}
	adb, err := findADB()
	if err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 18*time.Second)
	defer cancel()
	for round := 0; round < 2; round++ {
		conn, err := forward(ctx, adb, "localabstract:com.dathaze.pocketpad.local.debug.usb.v1")
		if err != nil {
			t.Fatal(err)
		}
		if err := handshake(conn, testHello); err != nil {
			conn.Close()
			t.Fatal(err)
		}
		neutral := [9]byte{0, 0, 8, 128, 128, 128, 128, 0, 0}
		expected := [][9]byte{neutral, {0x81, 0x04, 3, 31, 47, 198, 206, 179, 247}, neutral, neutral}
		for i, want := range expected {
			var got [9]byte
			if _, err := io.ReadFull(conn, got[:]); err != nil {
				t.Fatal(err)
			}
			if got != want {
				t.Fatalf("round %d frame %d expected %v got %v", round, i, want, got)
			}
		}
		conn.Close()
		time.Sleep(420 * time.Millisecond)
	}
}
