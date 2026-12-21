//go:build windows

package main

import (
	"sync"
	"syscall"
	"unsafe"
)

const (
	hkeyCurrentUser     = uintptr(0x80000001)
	keyQueryValue       = 0x0001
	keySetValue         = 0x0002
	regSZ               = 1
	regDword            = 4
	internetOptSettings = 39
	internetOptRefresh  = 37
	internetSettingsKey = `Software\Microsoft\Windows\CurrentVersion\Internet Settings`
	defaultProxyBypass  = `localhost;127.*;10.*;172.16.*;172.17.*;172.18.*;172.19.*;172.20.*;172.21.*;172.22.*;172.23.*;172.24.*;172.25.*;172.26.*;172.27.*;172.28.*;172.29.*;172.30.*;172.31.*;192.168.*;<local>`
)

var (
	advapi32              = syscall.NewLazyDLL("advapi32.dll")
	procRegOpenKeyExW     = advapi32.NewProc("RegOpenKeyExW")
	procRegQueryValueExW  = advapi32.NewProc("RegQueryValueExW")
	procRegSetValueExW    = advapi32.NewProc("RegSetValueExW")
	procRegDeleteValueW   = advapi32.NewProc("RegDeleteValueW")
	procRegCloseKey       = advapi32.NewProc("RegCloseKey")
	wininet               = syscall.NewLazyDLL("wininet.dll")
	procInternetSetOption = wininet.NewProc("InternetSetOptionW")
)

type proxyBackup struct {
	hasEnable   bool
	enable      uint32
	hasServer   bool
	server      string
	hasOverride bool
	overrideStr string
}

type SysProxyManager struct {
	mu     sync.Mutex
	active bool
	backup proxyBackup
}

func NewSysProxyManager() *SysProxyManager {
	return &SysProxyManager{}
}

func (m *SysProxyManager) IsActive() bool {
	m.mu.Lock()
	defer m.mu.Unlock()
	return m.active
}

func (m *SysProxyManager) Enable(serverAddr string) error {
	m.mu.Lock()
	defer m.mu.Unlock()

	hKey, err := regOpenKey(keyQueryValue | keySetValue)
	if err != nil {
		return err
	}
	defer procRegCloseKey.Call(hKey)

	if !m.active {
		m.backup = proxyBackup{}
		if v, ok := regReadDWORD(hKey, "ProxyEnable"); ok {
			m.backup.hasEnable = true
			m.backup.enable = v
		}
		if s, ok := regReadSZ(hKey, "ProxyServer"); ok {
			m.backup.hasServer = true
			m.backup.server = s
		}
		if s, ok := regReadSZ(hKey, "ProxyOverride"); ok {
			m.backup.hasOverride = true
			m.backup.overrideStr = s
		}
	}

	if err := regWriteDWORD(hKey, "ProxyEnable", 1); err != nil {
		return err
	}
	if err := regWriteSZ(hKey, "ProxyServer", serverAddr); err != nil {
		return err
	}
	if err := regWriteSZ(hKey, "ProxyOverride", defaultProxyBypass); err != nil {
		return err
	}
	notifyWinInetProxyChange()
	m.active = true
	return nil
}

func (m *SysProxyManager) Restore() error {
	m.mu.Lock()
	defer m.mu.Unlock()
	if !m.active {
		return nil
	}

	hKey, err := regOpenKey(keySetValue)
	if err != nil {
		return err
	}
	defer procRegCloseKey.Call(hKey)

	if m.backup.hasEnable {
		_ = regWriteDWORD(hKey, "ProxyEnable", m.backup.enable)
	} else {
		_ = regWriteDWORD(hKey, "ProxyEnable", 0)
	}
	if m.backup.hasServer {
		_ = regWriteSZ(hKey, "ProxyServer", m.backup.server)
	} else {
		regDeleteValue(hKey, "ProxyServer")
	}
	if m.backup.hasOverride {
		_ = regWriteSZ(hKey, "ProxyOverride", m.backup.overrideStr)
	} else {
		regDeleteValue(hKey, "ProxyOverride")
	}
	notifyWinInetProxyChange()
	m.active = false
	return nil
}

// ForceDisable ensures Windows System Proxy is turned off (e.g. clearing a stale
// third-party proxy like 127.0.0.1:2080 when G2Ray TUN Mode takes over).
func (m *SysProxyManager) ForceDisable() error {
	m.mu.Lock()
	defer m.mu.Unlock()

	hKey, err := regOpenKey(keyQueryValue | keySetValue)
	if err != nil {
		return err
	}
	defer procRegCloseKey.Call(hKey)

	if v, ok := regReadDWORD(hKey, "ProxyEnable"); ok && v != 0 {
		if err := regWriteDWORD(hKey, "ProxyEnable", 0); err != nil {
			return err
		}
		notifyWinInetProxyChange()
	}
	return nil
}

func regOpenKey(access uint32) (uintptr, error) {
	subKey, err := syscall.UTF16PtrFromString(internetSettingsKey)
	if err != nil {
		return 0, err
	}
	var hKey uintptr
	r1, _, _ := procRegOpenKeyExW.Call(
		hkeyCurrentUser,
		uintptr(unsafe.Pointer(subKey)),
		0,
		uintptr(access),
		uintptr(unsafe.Pointer(&hKey)),
	)
	if r1 != 0 {
		return 0, syscall.Errno(r1)
	}
	return hKey, nil
}

func regReadDWORD(hKey uintptr, name string) (uint32, bool) {
	valName, err := syscall.UTF16PtrFromString(name)
	if err != nil {
		return 0, false
	}
	var valType uint32
	var data uint32
	dataLen := uint32(unsafe.Sizeof(data))
	r1, _, _ := procRegQueryValueExW.Call(
		hKey,
		uintptr(unsafe.Pointer(valName)),
		0,
		uintptr(unsafe.Pointer(&valType)),
		uintptr(unsafe.Pointer(&data)),
		uintptr(unsafe.Pointer(&dataLen)),
	)
	if r1 != 0 || valType != regDword {
		return 0, false
	}
	return data, true
}

func regReadSZ(hKey uintptr, name string) (string, bool) {
	valName, err := syscall.UTF16PtrFromString(name)
	if err != nil {
		return "", false
	}
	var valType uint32
	var dataLen uint32
	r1, _, _ := procRegQueryValueExW.Call(
		hKey,
		uintptr(unsafe.Pointer(valName)),
		0,
		uintptr(unsafe.Pointer(&valType)),
		0,
		uintptr(unsafe.Pointer(&dataLen)),
	)
	if r1 != 0 || dataLen == 0 {
		return "", false
	}
	buf := make([]uint16, (dataLen+1)/2)
	r1, _, _ = procRegQueryValueExW.Call(
		hKey,
		uintptr(unsafe.Pointer(valName)),
		0,
		uintptr(unsafe.Pointer(&valType)),
		uintptr(unsafe.Pointer(&buf[0])),
		uintptr(unsafe.Pointer(&dataLen)),
	)
	if r1 != 0 || valType != regSZ {
		return "", false
	}
	return syscall.UTF16ToString(buf), true
}

func regWriteDWORD(hKey uintptr, name string, val uint32) error {
	valName, err := syscall.UTF16PtrFromString(name)
	if err != nil {
		return err
	}
	r1, _, _ := procRegSetValueExW.Call(
		hKey,
		uintptr(unsafe.Pointer(valName)),
		0,
		regDword,
		uintptr(unsafe.Pointer(&val)),
		4,
	)
	if r1 != 0 {
		return syscall.Errno(r1)
	}
	return nil
}

func regWriteSZ(hKey uintptr, name, val string) error {
	valName, err := syscall.UTF16PtrFromString(name)
	if err != nil {
		return err
	}
	utf16Val, err := syscall.UTF16FromString(val)
	if err != nil {
		return err
	}
	r1, _, _ := procRegSetValueExW.Call(
		hKey,
		uintptr(unsafe.Pointer(valName)),
		0,
		regSZ,
		uintptr(unsafe.Pointer(&utf16Val[0])),
		uintptr(len(utf16Val)*2),
	)
	if r1 != 0 {
		return syscall.Errno(r1)
	}
	return nil
}

func regDeleteValue(hKey uintptr, name string) {
	valName, err := syscall.UTF16PtrFromString(name)
	if err != nil {
		return
	}
	_, _, _ = procRegDeleteValueW.Call(hKey, uintptr(unsafe.Pointer(valName)))
}

func notifyWinInetProxyChange() {
	_, _, _ = procInternetSetOption.Call(0, internetOptSettings, 0, 0)
	_, _, _ = procInternetSetOption.Call(0, internetOptRefresh, 0, 0)
}
