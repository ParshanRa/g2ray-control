//go:build windows

package main

import (
	"fmt"
	"net"
	"os/exec"
	"strconv"
	"strings"
	"syscall"
	"time"
	"unsafe"
)

const (
	tunInterfaceName = "g2ray-tun"
	tunAddressIP     = "172.19.0.1"
	tunAddressMask   = "255.255.255.252"
	tunRouteGateway  = "172.19.0.2"
)

var (
	iphlpapi         = syscall.NewLazyDLL("iphlpapi.dll")
	procGetBestRoute = iphlpapi.NewProc("GetBestRoute")
)

// PhysicalUplink identifies the active physical Windows network interface used
// to carry Xray's own outbound traffic outside the TUN adapter (preventing loops).
type PhysicalUplink struct {
	IfIndex int
	Name    string
	Gateway string
}

// mibIPForwardRow matches Win32 MIB_IPFORWARDROW (14 uint32 fields = 56 bytes).
type mibIPForwardRow struct {
	ForwardDest      uint32
	ForwardMask      uint32
	ForwardPolicy    uint32
	ForwardNextHop   uint32
	ForwardIfIndex   uint32
	ForwardType      uint32
	ForwardProto     uint32
	ForwardAge       uint32
	ForwardNextHopAS uint32
	ForwardMetric1   uint32
	ForwardMetric2   uint32
	ForwardMetric3   uint32
	ForwardMetric4   uint32
	ForwardMetric5   uint32
}

func dwordToIPv4(v uint32) string {
	return net.IPv4(byte(v), byte(v>>8), byte(v>>16), byte(v>>24)).String()
}

// DetectPhysicalUplink determines the best physical Windows interface & gateway
// reaching public IPv4 destinations (8.8.8.8).
func DetectPhysicalUplink() (PhysicalUplink, error) {
	// 8.8.8.8 in network byte order (little-endian DWORD = 0x08080808)
	var row mibIPForwardRow
	r1, _, _ := procGetBestRoute.Call(
		uintptr(0x08080808),
		0,
		uintptr(unsafe.Pointer(&row)),
	)
	if r1 != 0 {
		return PhysicalUplink{}, fmt.Errorf("یافتن مسیر شبکه اصلی ویندوز ناموفق بود (کد %d)", r1)
	}

	ifIndex := int(row.ForwardIfIndex)
	iface, err := net.InterfaceByIndex(ifIndex)
	if err != nil {
		return PhysicalUplink{}, fmt.Errorf("یافتن کارت شبکه اصلی ناموفق بود: %w", err)
	}

	lowerName := strings.ToLower(iface.Name)
	if lowerName == strings.ToLower(tunInterfaceName) ||
		strings.Contains(lowerName, "tailscale") ||
		strings.Contains(lowerName, "wintun") {
		return PhysicalUplink{}, fmt.Errorf("کارت شبکه شناسایی‌شده (%s) مجازی است؛ لطفاً اتصال اینترنت اصلی را بررسی کنید", iface.Name)
	}

	gw := ""
	if row.ForwardNextHop != 0 {
		gw = dwordToIPv4(row.ForwardNextHop)
	}
	return PhysicalUplink{
		IfIndex: ifIndex,
		Name:    iface.Name,
		Gateway: gw,
	}, nil
}

func runHiddenCmd(name string, args ...string) error {
	cmd := exec.Command(name, args...)
	cmd.SysProcAttr = &syscall.SysProcAttr{
		HideWindow:    true,
		CreationFlags: 0x08000000, // CREATE_NO_WINDOW
	}
	out, err := cmd.CombinedOutput()
	if err != nil {
		msg := strings.TrimSpace(string(out))
		if msg == "" {
			msg = err.Error()
		}
		return fmt.Errorf("%s %s: %s", name, strings.Join(args, " "), msg)
	}
	return nil
}

// ConfigureTunInterface waits for Wintun to create tunName, assigns IPv4 address,
// MTU, metric, DNS servers, and /1 split default routes so 100% of IPv4 system
// traffic (and DNS) flows through g2ray-tun without deleting the original default route.
func ConfigureTunInterface(tunName string) (int, error) {
	var iface *net.Interface
	deadline := time.Now().Add(5 * time.Second)
	for time.Now().Before(deadline) {
		if found, err := net.InterfaceByName(tunName); err == nil {
			iface = found
			break
		}
		time.Sleep(150 * time.Millisecond)
	}
	if iface == nil {
		return 0, fmt.Errorf("کارت شبکه مجازی %s توسط Wintun ساخته نشد", tunName)
	}
	tunIdx := iface.Index
	idxStr := strconv.Itoa(tunIdx)

	steps := [][]string{
		{"netsh", "interface", "ipv4", "set", "address", fmt.Sprintf("name=%s", tunName), "source=static", fmt.Sprintf("address=%s", tunAddressIP), fmt.Sprintf("mask=%s", tunAddressMask), "gateway=none"},
		{"netsh", "interface", "ipv4", "set", "subinterface", tunName, "mtu=1500", "store=active"},
		{"netsh", "interface", "ipv4", "set", "interface", tunName, "metric=1"},
		{"netsh", "interface", "ipv4", "set", "dnsservers", fmt.Sprintf("name=%s", tunName), "source=static", "address=1.1.1.1", "register=none", "validate=no"},
		{"netsh", "interface", "ipv4", "add", "dnsservers", fmt.Sprintf("name=%s", tunName), "address=8.8.8.8", "index=2", "validate=no"},
	}
	for _, s := range steps {
		if err := runHiddenCmd(s[0], s[1:]...); err != nil {
			return tunIdx, err
		}
	}

	// Best-effort cleanup of any stale /1 split routes on this interface
	_ = runHiddenCmd("route", "delete", "0.0.0.0", "mask", "128.0.0.0", "if", idxStr)
	_ = runHiddenCmd("route", "delete", "128.0.0.0", "mask", "128.0.0.0", "if", idxStr)

	// Add /1 split routes covering 100% of IPv4 space, beating all /0 routes
	// (Wi-Fi metric 35, Tailscale metric 5, etc.) while keeping LAN /24 intact.
	if err := runHiddenCmd("route", "add", "0.0.0.0", "mask", "128.0.0.0", tunRouteGateway, "metric", "1", "if", idxStr); err != nil {
		CleanupTunRoutes(tunIdx)
		return 0, err
	}
	if err := runHiddenCmd("route", "add", "128.0.0.0", "mask", "128.0.0.0", tunRouteGateway, "metric", "1", "if", idxStr); err != nil {
		CleanupTunRoutes(tunIdx)
		return 0, err
	}
	_ = runHiddenCmd("ipconfig", "/flushdns")
	return tunIdx, nil
}

// CleanupTunRoutes removes the /1 split routes injected for g2ray-tun and flushes Windows DNS cache.
func CleanupTunRoutes(tunIdx int) {
	if tunIdx <= 0 {
		return
	}
	idxStr := strconv.Itoa(tunIdx)
	_ = runHiddenCmd("route", "delete", "0.0.0.0", "mask", "128.0.0.0", "if", idxStr)
	_ = runHiddenCmd("route", "delete", "128.0.0.0", "mask", "128.0.0.0", "if", idxStr)
	_ = runHiddenCmd("ipconfig", "/flushdns")
}
