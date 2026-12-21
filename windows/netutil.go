package main

import (
	"net"
	"sort"
	"strings"
)

type lanCandidate struct {
	priority int
	ip       string
}

func GetLocalLanIPv4Addresses() []string {
	ifaces, err := net.Interfaces()
	if err != nil {
		return []string{}
	}
	var cands []lanCandidate
	seen := map[string]bool{}
	for _, iface := range ifaces {
		if iface.Flags&net.FlagUp == 0 || iface.Flags&net.FlagLoopback != 0 {
			continue
		}
		name := strings.ToLower(iface.Name)
		// Skip common virtual / VPN / WSL adapters
		if strings.Contains(name, "wsl") || strings.Contains(name, "hyper-v") ||
			strings.Contains(name, "vethernet") || strings.Contains(name, "virtualbox") ||
			strings.Contains(name, "vmware") || strings.Contains(name, "loopback") ||
			strings.Contains(name, "tun") || strings.Contains(name, "tap") {
			continue
		}
		priority := 4
		switch {
		case strings.Contains(name, "wi-fi") || strings.Contains(name, "wifi") || strings.Contains(name, "wlan"):
			priority = 0
		case strings.Contains(name, "ethernet"):
			priority = 1
		case strings.Contains(name, "local area connection"):
			priority = 2
		}

		addrs, err := iface.Addrs()
		if err != nil {
			continue
		}
		for _, a := range addrs {
			ipNet, ok := a.(*net.IPNet)
			if !ok || ipNet.IP == nil {
				continue
			}
			ip4 := ipNet.IP.To4()
			if ip4 == nil || ip4.IsLoopback() || ip4.IsLinkLocalUnicast() {
				continue
			}
			if !ip4.IsPrivate() {
				continue
			}
			s := ip4.String()
			if strings.HasPrefix(s, "10.10.14.") || seen[s] {
				continue
			}
			seen[s] = true
			cands = append(cands, lanCandidate{priority: priority, ip: s})
		}
	}
	sort.Slice(cands, func(i, j int) bool {
		if cands[i].priority != cands[j].priority {
			return cands[i].priority < cands[j].priority
		}
		return cands[i].ip < cands[j].ip
	})
	out := make([]string, len(cands))
	for i, c := range cands {
		out[i] = c.ip
	}
	return out
}
