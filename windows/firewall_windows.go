//go:build windows

package main

import (
	"fmt"
	"syscall"
	"unsafe"
)

var (
	shell32           = syscall.NewLazyDLL("shell32.dll")
	procShellExecuteW = shell32.NewProc("ShellExecuteW")
)

// AllowLanFirewallRules triggers a UAC prompt to add inbound Windows Firewall rules
// for G2Ray Control's SOCKS5 (10808) and HTTP (10809) proxy ports on private/domain networks.
func AllowLanFirewallRules() error {
	verb, _ := syscall.UTF16PtrFromString("runas")
	file, _ := syscall.UTF16PtrFromString("cmd.exe")
	paramsStr := fmt.Sprintf(
		`/c netsh advfirewall firewall delete rule name="G2Ray Control SOCKS5 (%d)" >nul 2>&1 & `+
			`netsh advfirewall firewall delete rule name="G2Ray Control HTTP (%d)" >nul 2>&1 & `+
			`netsh advfirewall firewall add rule name="G2Ray Control SOCKS5 (%d)" dir=in action=allow protocol=TCP localport=%d profile=private,domain & `+
			`netsh advfirewall firewall add rule name="G2Ray Control HTTP (%d)" dir=in action=allow protocol=TCP localport=%d profile=private,domain`,
		SocksPort, HTTPPort, SocksPort, SocksPort, HTTPPort, HTTPPort,
	)
	params, _ := syscall.UTF16PtrFromString(paramsStr)
	r1, _, _ := procShellExecuteW.Call(
		0,
		uintptr(unsafe.Pointer(verb)),
		uintptr(unsafe.Pointer(file)),
		uintptr(unsafe.Pointer(params)),
		0,
		0, // SW_HIDE
	)
	if r1 <= 32 {
		return fmt.Errorf("اجرای دستور فایروال لغو یا با خطا مواجه شد (کد %d)", r1)
	}
	return nil
}
