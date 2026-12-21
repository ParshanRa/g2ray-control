package main

import (
	"encoding/json"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"
)

func TestDetectPhysicalUplink(t *testing.T) {
	u, err := DetectPhysicalUplink()
	if err != nil {
		t.Fatalf("DetectPhysicalUplink failed: %v", err)
	}
	t.Logf("Detected uplink: Name=%q IfIndex=%d Gateway=%q", u.Name, u.IfIndex, u.Gateway)
	if u.Name == "" || u.IfIndex <= 0 {
		t.Fatalf("invalid uplink returned: %+v", u)
	}
	if strings.EqualFold(u.Name, tunInterfaceName) {
		t.Fatalf("uplink must not be TUN interface %s", tunInterfaceName)
	}
}

func TestBuildXrayConfigTunStructure(t *testing.T) {
	uplink := PhysicalUplink{IfIndex: 13, Name: "Wi-Fi", Gateway: "192.0.2.1"}
	nodes := []G2RayNodeConfig{{
		Domain:    "example-8080.app.github.dev",
		UUID:      "00000000-0000-4000-8000-000000000001",
		XhttpMode: "packet-up",
	}}
	raw, err := BuildXrayConfig(nodes, false, "", true, true, uplink)
	if err != nil {
		t.Fatalf("BuildXrayConfig failed: %v", err)
	}

	var parsed map[string]any
	if err := json.Unmarshal(raw, &parsed); err != nil {
		t.Fatalf("invalid JSON: %v", err)
	}

	// Ensure bogus unsupported fields are NOT present
	rawStr := string(raw)
	for _, banned := range []string{"autoSystemRoutingTable", "autoOutboundsInterface", "autoSystemDnsToGateway"} {
		if strings.Contains(rawStr, banned) {
			t.Fatalf("config contains unsupported Xray 26.3.27 TUN field: %s", banned)
		}
	}

	// Verify exact proxy/tun schema
	inbounds := parsed["inbounds"].([]any)
	tunIn := inbounds[0].(map[string]any)
	if tunIn["protocol"] != "tun" {
		t.Fatalf("expected first inbound protocol=tun, got %v", tunIn["protocol"])
	}
	settings := tunIn["settings"].(map[string]any)
	if settings["name"] != tunInterfaceName {
		t.Fatalf("expected tun name %q, got %v", tunInterfaceName, settings["name"])
	}
	if settings["MTU"] != float64(1500) {
		t.Fatalf("expected MTU=1500, got %v", settings["MTU"])
	}

	// Verify g2ray-exit and direct both bind to Wi-Fi
	outbounds := parsed["outbounds"].([]any)
	for _, ob := range outbounds {
		m := ob.(map[string]any)
		tag := m["tag"].(string)
		ss := m["streamSettings"].(map[string]any)
		so := ss["sockopt"].(map[string]any)
		if so["interface"] != "Wi-Fi" {
			t.Fatalf("outbound %s missing sockopt.interface=Wi-Fi: %+v", tag, so)
		}
	}

	// Verify dns block exists
	dnsObj, ok := parsed["dns"].(map[string]any)
	if !ok || dnsObj["tag"] != "dns-out" {
		t.Fatalf("missing dns-out block: %+v", parsed["dns"])
	}
}

func TestBuildXrayConfigTunWithRelayBindsRelayOnly(t *testing.T) {
	uplink := PhysicalUplink{IfIndex: 13, Name: "Wi-Fi", Gateway: "192.0.2.1"}
	nodes := []G2RayNodeConfig{{
		Domain:    "example-8080.app.github.dev",
		UUID:      "00000000-0000-4000-8000-000000000001",
		XhttpMode: "packet-up",
	}}
	relayURI := "vless://11111111-1111-1111-1111-111111111111@1.2.3.4:443?encryption=none&security=tls&sni=example.com&type=ws&path=%2Fws#test"
	raw, err := BuildXrayConfig(nodes, true, relayURI, true, true, uplink)
	if err != nil {
		t.Fatalf("BuildXrayConfig with relay failed: %v", err)
	}
	var parsed map[string]any
	if err := json.Unmarshal(raw, &parsed); err != nil {
		t.Fatalf("invalid JSON: %v", err)
	}
	outbounds := parsed["outbounds"].([]any)
	for _, ob := range outbounds {
		m := ob.(map[string]any)
		tag := m["tag"].(string)
		so := m["streamSettings"].(map[string]any)["sockopt"].(map[string]any)
		switch tag {
		case "g2ray-exit":
			if so["dialerProxy"] != "relay-hop" {
				t.Fatalf("g2ray-exit must use dialerProxy=relay-hop, got %+v", so)
			}
			if _, hasIf := so["interface"]; hasIf {
				t.Fatalf("g2ray-exit must NOT set interface when using relay-hop")
			}
		case "relay-hop", "direct":
			if so["interface"] != "Wi-Fi" {
				t.Fatalf("%s must bind interface=Wi-Fi, got %+v", tag, so)
			}
		}
	}

	// Validate proxy-equivalent config (same dns-out + relay-hop + sockopt.interface) against xray.exe
	binDir := filepath.Join(os.Getenv("LOCALAPPDATA"), "G2RayControl", "bin")
	xrayBin := filepath.Join(binDir, "xray-26.3.27.exe")
	if _, err := os.Stat(xrayBin); err == nil {
		// Replace tun-in with omitted list so non-admin test runs xray -test cleanly
		inbounds := parsed["inbounds"].([]any)[1:]
		parsed["inbounds"] = inbounds
		rules := parsed["routing"].(map[string]any)["rules"].([]any)
		proxyRule := rules[len(rules)-1].(map[string]any)
		proxyRule["inboundTag"] = []string{"socks-in", "http-in"}
		tmpCfg := filepath.Join(t.TempDir(), "relay_if_test.json")
		b, _ := json.Marshal(parsed)
		_ = os.WriteFile(tmpCfg, b, 0o600)
		cmd := exec.Command(xrayBin, "run", "-test", "-c", tmpCfg)
		cmd.Dir = binDir
		out, err := cmd.CombinedOutput()
		if err != nil {
			t.Fatalf("xray -test failed: %v\n%s", err, string(out))
		}
		t.Logf("xray -test output OK")
	}
}

func TestGitHubClientIgnoresEnvProxy(t *testing.T) {
	t.Setenv("HTTP_PROXY", "http://127.0.0.1:1")
	t.Setenv("HTTPS_PROXY", "http://127.0.0.1:1")
	t.Setenv("http_proxy", "http://127.0.0.1:1")
	t.Setenv("https_proxy", "http://127.0.0.1:1")

	gh := NewGitHubClient()
	resp, err := gh.httpClient.Get("https://api.github.com/")
	if err != nil {
		t.Fatalf("expected direct connection ignoring env proxy, got error: %v", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		t.Fatalf("expected HTTP 200 from api.github.com, got %d", resp.StatusCode)
	}
	t.Logf("Direct api.github.com succeeded with HTTP %d while env proxy pointed to dead port 127.0.0.1:1", resp.StatusCode)
}
