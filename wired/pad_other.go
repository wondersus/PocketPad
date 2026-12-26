//go:build !windows || !amd64

package main

import "errors"

func openPad() (gamepad, error) {
	return nil, errors.New("虚拟手柄需要 Windows x64。可用 -test 在本机检查 USB 数据")
}
