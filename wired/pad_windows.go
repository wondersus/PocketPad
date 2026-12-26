//go:build windows && amd64

package main

import (
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"sync"
	"syscall"
	"unsafe"
)

const vigemOK = 0x20000000

type windowsPad struct {
	mu             sync.Mutex
	dll            *syscall.LazyDLL
	free           *syscall.LazyProc
	disconnect     *syscall.LazyProc
	targetFree     *syscall.LazyProc
	remove         *syscall.LazyProc
	update         *syscall.LazyProc
	client, target uintptr
	attached       bool
	buffer         [32]byte
}

func openPad() (gamepad, error) {
	exe, err := os.Executable()
	if err != nil || !filepath.IsAbs(exe) {
		return nil, errors.New("找不到接收器所在的文件夹")
	}
	dll := syscall.NewLazyDLL(filepath.Join(filepath.Dir(exe), "ViGEmClient.dll"))
	if err := dll.Load(); err != nil {
		return nil, fmt.Errorf("无法加载 ViGEmClient.dll，请将 64 位文件与接收器放在一起（%w）", err)
	}
	p := &windowsPad{
		dll:        dll,
		free:       dll.NewProc("vigem_free"),
		disconnect: dll.NewProc("vigem_disconnect"),
		targetFree: dll.NewProc("vigem_target_free"),
		remove:     dll.NewProc("vigem_target_remove"),
		update:     dll.NewProc("vigem_target_x360_update"),
	}
	defer func() {
		if !p.attached {
			p.Close()
		}
	}()
	alloc := dll.NewProc("vigem_alloc")
	connect := dll.NewProc("vigem_connect")
	targetAlloc := dll.NewProc("vigem_target_x360_alloc")
	add := dll.NewProc("vigem_target_add")
	// Resolve even cleanup calls before allocating anything. LazyProc.Call
	// would otherwise panic if the supplied DLL lacked an export.
	for _, proc := range []*syscall.LazyProc{
		alloc, p.free, connect, p.disconnect, targetAlloc, p.targetFree, add, p.remove, p.update,
	} {
		if err := proc.Find(); err != nil {
			return nil, fmt.Errorf("ViGEmClient.dll 版本不兼容，缺少 %s", proc.Name)
		}
	}
	p.client, _, _ = alloc.Call()
	if p.client == 0 {
		return nil, errors.New("无法初始化虚拟手柄客户端")
	}
	status, _, _ := connect.Call(p.client)
	if uint32(status) != vigemOK {
		return nil, fmt.Errorf("无法连接虚拟手柄驱动，请检查 ViGEmBus 是否已安装（0x%08X）", uint32(status))
	}
	p.target, _, _ = targetAlloc.Call()
	if p.target == 0 {
		return nil, errors.New("无法创建 Xbox 360 虚拟手柄")
	}
	status, _, _ = add.Call(p.client, p.target)
	if uint32(status) != vigemOK {
		return nil, fmt.Errorf("无法接入虚拟手柄（0x%08X）", uint32(status))
	}
	p.attached = true
	return p, nil
}

func (p *windowsPad) Send(raw [9]byte) error {
	p.mu.Lock()
	defer p.mu.Unlock()
	if !p.attached {
		return errors.New("虚拟手柄已断开")
	}
	return p.submit(mapXUSB(raw))
}

func (p *windowsPad) submit(report xusbReport) error {
	// Win64 passes a 12-byte struct by reference to a 16-byte aligned copy.
	base := unsafe.Pointer(&p.buffer[0])
	frame := (*xusbReport)(unsafe.Add(base, -uintptr(base)&15))
	*frame = report
	status, _, _ := p.update.Call(p.client, p.target, uintptr(unsafe.Pointer(frame)))
	if uint32(status) != vigemOK {
		return fmt.Errorf("发送手柄输入失败（0x%08X）", uint32(status))
	}
	return nil
}

func (p *windowsPad) Close() {
	p.mu.Lock()
	defer p.mu.Unlock()
	if p.dll == nil {
		return
	}
	if p.attached {
		if err := p.submit(xusbReport{}); err != nil {
			fmt.Fprintln(os.Stderr, "松开按键时出错，仍将移除手柄。", err)
		}
		status, _, _ := p.remove.Call(p.client, p.target)
		if uint32(status) != vigemOK {
			fmt.Fprintf(os.Stderr, "移除虚拟手柄失败（0x%08X）\n", uint32(status))
		}
		p.attached = false
	}
	if p.client != 0 {
		p.disconnect.Call(p.client)
		if p.target != 0 {
			p.targetFree.Call(p.target)
			p.target = 0
		}
		p.free.Call(p.client)
		p.client = 0
	}
	if err := syscall.FreeLibrary(syscall.Handle(p.dll.Handle())); err != nil {
		fmt.Fprintln(os.Stderr, "释放 ViGEmClient.dll 失败。", err)
	}
	p.dll = nil
}
