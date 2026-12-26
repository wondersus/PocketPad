package main

import (
	"io"
	"net"
	"testing"
)

type recorder [][9]byte

func (r *recorder) Send(data [9]byte) error { *r = append(*r, data); return nil }
func (r *recorder) Close()                  {}

func TestPartialReportsAndHeartbeat(t *testing.T) {
	client, phone := net.Pipe()
	defer client.Close()
	neutral := [9]byte{0, 0, 8, 128, 128, 128, 128, 0, 0}
	press := neutral
	press[0] = 1
	go func() {
		defer phone.Close()
		hello := make([]byte, 8)
		io.ReadFull(phone, hello)
		phone.Write(hello)
		for _, data := range [][9]byte{neutral, press, press, neutral} {
			phone.Write(data[:2])
			phone.Write(data[2:])
		}
		phone.Write([]byte{1, 2})
	}()
	if err := handshake(client, testHello); err != nil {
		t.Fatal(err)
	}
	var r recorder
	if err := pump(client, &r); err != io.ErrUnexpectedEOF {
		t.Fatal(err)
	}
	if len(r) != 3 || r[0] != neutral || r[1] != press || r[2] != neutral {
		t.Fatal(r)
	}
}

func TestBadHandshakeAndHatRejected(t *testing.T) {
	a, b := net.Pipe()
	defer a.Close()
	go func() {
		defer b.Close()
		io.ReadFull(b, make([]byte, 8))
		io.WriteString(b, "INVALID!")
		b.Write([]byte{0, 0, 9, 0, 0, 0, 0, 0, 0})
	}()
	if handshake(a, normalHello) == nil {
		t.Fatal("bad handshake")
	}
	var r recorder
	if pump(a, &r) == nil || len(r) != 0 {
		t.Fatal("bad hat")
	}
}
