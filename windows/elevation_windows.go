//go:build windows

package main

import (
	"fmt"
	"os"
	"path/filepath"
	"syscall"
	"unsafe"
)

const (
	tokenQuery     = 0x0008
	tokenElevation = 20
	swShowNormal   = 1
)

var (
	procOpenProcessToken    = advapi32.NewProc("OpenProcessToken")
	procGetTokenInformation = advapi32.NewProc("GetTokenInformation")
)

type winTokenElevation struct {
	TokenIsElevated uint32
}

// IsElevated reports whether the current Windows process holds elevated administrator privileges.
func IsElevated() bool {
	procHandle, err := syscall.GetCurrentProcess()
	if err != nil {
		return false
	}
	var token syscall.Token
	r1, _, _ := procOpenProcessToken.Call(
		uintptr(procHandle),
		tokenQuery,
		uintptr(unsafe.Pointer(&token)),
	)
	if r1 == 0 {
		return false
	}
	defer token.Close()

	var elev winTokenElevation
	var outLen uint32
	r1, _, _ = procGetTokenInformation.Call(
		uintptr(token),
		tokenElevation,
		uintptr(unsafe.Pointer(&elev)),
		uintptr(unsafe.Sizeof(elev)),
		uintptr(unsafe.Pointer(&outLen)),
	)
	if r1 == 0 {
		return false
	}
	return elev.TokenIsElevated != 0
}

// RelaunchAsAdmin triggers a UAC elevation prompt to start a fresh Administrator instance of this executable.
func RelaunchAsAdmin() error {
	exePath, err := os.Executable()
	if err != nil {
		return fmt.Errorf("خطا در یافتن مسیر برنامه: %w", err)
	}
	verb, _ := syscall.UTF16PtrFromString("runas")
	file, _ := syscall.UTF16PtrFromString(exePath)
	dir, _ := syscall.UTF16PtrFromString(filepath.Dir(exePath))
	r1, _, _ := procShellExecuteW.Call(
		0,
		uintptr(unsafe.Pointer(verb)),
		uintptr(unsafe.Pointer(file)),
		0,
		uintptr(unsafe.Pointer(dir)),
		swShowNormal,
	)
	if r1 <= 32 {
		return fmt.Errorf("اجرا با دسترسی مدیر لغو یا با خطا مواجه شد (کد %d)", r1)
	}
	return nil
}
