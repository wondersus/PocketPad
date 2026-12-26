package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"io"
	"net"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"time"
)

type gamepad interface {
	Send([9]byte) error
	Close()
}

const endpoint = "localabstract:com.dathaze.pocketpad.local.usb.v1"
const normalHello = "PPADUSB1"
const testHello = "PPADMON1"

func findADB() (string, error) {
	name := "adb"
	if runtime.GOOS == "windows" {
		name += ".exe"
	}
	if exe, err := os.Executable(); err == nil {
		for _, dir := range []string{"platform-tools", ""} {
			path := filepath.Join(filepath.Dir(exe), dir, name)
			if info, err := os.Stat(path); err == nil && info.Mode().IsRegular() {
				return path, nil
			}
		}
	}
	if path, err := exec.LookPath(name); err == nil {
		return path, nil
	}
	return "", errors.New("找不到 ADB。请将 Google 的 platform-tools 文件夹放在接收器旁边")
}

func forward(ctx context.Context, adb, target string) (net.Conn, error) {
	cmdCtx, cancel := context.WithTimeout(ctx, 8*time.Second)
	defer cancel()
	// -d restricts selection to one physical USB transport. Never hijack a fixed port.
	output, err := exec.CommandContext(cmdCtx, adb, "-d", "forward", "tcp:0", target).Output()
	if err != nil {
		return nil, errors.New("未找到唯一可用的 USB 手机。请检查数据线、USB 调试授权，并且只连接一台手机")
	}
	port, err := strconv.Atoi(strings.TrimSpace(string(output)))
	if err != nil || port < 1 || port > 65535 {
		return nil, errors.New("ADB 未返回有效端口，请更新 platform-tools")
	}
	number := strconv.Itoa(port)
	// Remove just this temporary listener after dialing. The existing stream stays open.
	defer func() {
		cleanCtx, stop := context.WithTimeout(context.Background(), 2*time.Second)
		defer stop()
		if err := exec.CommandContext(cleanCtx, adb, "-d", "forward", "--remove", "tcp:"+number).Run(); err != nil {
			fmt.Fprintln(os.Stderr, "清理临时 USB 转发失败，请检查数据线。")
		}
	}()
	return (&net.Dialer{Timeout: 2 * time.Second}).DialContext(ctx, "tcp", "127.0.0.1:"+number)
}

func handshake(conn net.Conn, hello string) error {
	if err := conn.SetDeadline(time.Now().Add(2 * time.Second)); err != nil {
		return err
	}
	if _, err := io.WriteString(conn, hello); err != nil {
		return err
	}
	var ack [8]byte
	if _, err := io.ReadFull(conn, ack[:]); err != nil {
		return err
	}
	if string(ack[:]) != hello {
		return errors.New("错误的握手响应")
	}
	return nil
}

func pump(conn net.Conn, pad gamepad) error {
	var previous [9]byte
	first := true
	for {
		if err := conn.SetReadDeadline(time.Now().Add(1250 * time.Millisecond)); err != nil {
			return err
		}
		var report [9]byte
		if _, err := io.ReadFull(conn, report[:]); err != nil {
			return err
		}
		if report[1]&0xe0 != 0 || report[2] > 8 {
			return errors.New("手柄数据格式不匹配")
		}
		if !first && report == previous {
			continue
		}
		if err := pad.Send(report); err != nil {
			return err
		}
		previous, first = report, false
	}
}

type monitor struct{}

func (monitor) Close() {}
func (monitor) Send(r [9]byte) error {
	fmt.Printf("Buttons=%04X  D-pad=%d  L=(%3d,%3d) R=(%3d,%3d) LT=%3d RT=%3d\n",
		uint16(r[0])|uint16(r[1])<<8, r[2], r[3], r[4], r[5], r[6], r[7], r[8])
	return nil
}

func run(ctx context.Context, test bool) error {
	adb, err := findADB()
	if err != nil {
		return err
	}
	var pad gamepad = monitor{}
	hello := testHello
	if !test {
		pad, err = openPad()
		if err != nil {
			return err
		}
		hello = normalHello
	}
	defer pad.Close()
	conn, err := forward(ctx, adb, endpoint)
	if err != nil {
		return err
	}
	defer conn.Close()
	stop := context.AfterFunc(ctx, func() { conn.Close() })
	defer stop()
	if err := handshake(conn, hello); err != nil {
		return fmt.Errorf("请在 PocketPad 中点「连接 → USB 有线连接 → 启用 USB」，再运行接收器（%w）", err)
	}
	if test {
		fmt.Println("USB 输入测试 · 只显示按键，不创建虚拟手柄。")
	} else {
		fmt.Println("USB 手柄已连接。保持窗口开启，按 Win + R 输入 joy.cpl 可测试手柄。")
	}
	if err := pump(conn, pad); ctx.Err() == nil {
		return fmt.Errorf("连接结束，已释放手柄。请检查手机界面和接线，重新运行接收器（%w）", err)
	}
	return nil
}

func main() {
	test := flag.Bool("test", false, "只测试 USB 传输，不创建虚拟手柄")
	flag.Parse()
	fmt.Println("PocketPad USB · Ctrl+C 退出")
	ctx, cancel := signal.NotifyContext(context.Background(), os.Interrupt)
	defer cancel()
	if err := run(ctx, *test); err != nil && ctx.Err() == nil {
		fmt.Fprintln(os.Stderr, err)
		if runtime.GOOS == "windows" {
			fmt.Println("按回车键关闭。")
			fmt.Scanln()
		}
		os.Exit(1)
	}
}
