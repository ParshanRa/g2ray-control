package main

import (
	"encoding/base64"
	"errors"
	"fmt"
	"net/url"
	"strconv"
	"strings"
)

func ParseVlessToOutbound(vlessURI, tag string) (map[string]any, error) {
	trimmed := strings.TrimSpace(vlessURI)
	if !strings.HasPrefix(strings.ToLower(trimmed), "vless://") {
		return nil, errors.New("لینک باید با vless:// شروع شود")
	}
	u, err := url.Parse(trimmed)
	if err != nil {
		return nil, fmt.Errorf("ساختار لینک نامعتبر است: %w", err)
	}
	uuid := strings.TrimSpace(u.User.Username())
	if uuid == "" {
		return nil, errors.New("UUID در لینک یافت نشد")
	}
	host := strings.TrimSpace(u.Hostname())
	if host == "" {
		return nil, errors.New("آدرس سرور در لینک نامعتبر است")
	}
	port := 443
	if p := u.Port(); p != "" {
		if parsed, err := strconv.Atoi(p); err == nil && parsed > 0 {
			port = parsed
		}
	}
	params := u.Query()
	encryption := params.Get("encryption")
	if encryption == "" {
		encryption = "none"
	}
	flow := params.Get("flow")
	network := strings.ToLower(params.Get("type"))
	if network == "" {
		network = "tcp"
	}
	security := strings.ToLower(params.Get("security"))
	if security == "" {
		security = "none"
	}

	userObj := map[string]any{
		"id":         uuid,
		"encryption": encryption,
	}
	if flow != "" {
		userObj["flow"] = flow
	}
	serverObj := map[string]any{
		"address": host,
		"port":    port,
		"users":   []any{userObj},
	}

	streamSettings := map[string]any{
		"network":  network,
		"security": security,
	}

	switch security {
	case "tls":
		sni := firstNonEmpty(params.Get("sni"), params.Get("host"), host)
		fp := firstNonEmpty(params.Get("fp"), "chrome")
		tlsObj := map[string]any{
			"serverName":  sni,
			"fingerprint": fp,
		}
		if alpnRaw := params.Get("alpn"); alpnRaw != "" {
			var alpn []string
			for _, p := range strings.Split(alpnRaw, ",") {
				p = strings.TrimSpace(p)
				if p != "" {
					alpn = append(alpn, p)
				}
			}
			if len(alpn) > 0 {
				tlsObj["alpn"] = alpn
			}
		}
		if params.Get("allowInsecure") == "1" || params.Get("insecure") == "1" {
			tlsObj["allowInsecure"] = true
		}
		streamSettings["tlsSettings"] = tlsObj
	case "reality":
		sni := firstNonEmpty(params.Get("sni"), host)
		realityObj := map[string]any{
			"serverName":  sni,
			"fingerprint": firstNonEmpty(params.Get("fp"), "chrome"),
			"publicKey":   params.Get("pbk"),
			"shortId":     params.Get("sid"),
		}
		if spx := params.Get("spx"); spx != "" {
			realityObj["spiderX"] = spx
		}
		streamSettings["realitySettings"] = realityObj
	}

	switch network {
	case "ws":
		streamSettings["wsSettings"] = map[string]any{
			"path": firstNonEmpty(params.Get("path"), "/"),
			"host": firstNonEmpty(params.Get("host"), params.Get("sni"), host),
		}
	case "xhttp", "splithttp":
		streamSettings["network"] = "xhttp"
		xhttp := map[string]any{
			"path": firstNonEmpty(params.Get("path"), "/"),
			"host": firstNonEmpty(params.Get("host"), params.Get("sni"), host),
		}
		if mode := params.Get("mode"); mode != "" {
			xhttp["mode"] = mode
		}
		streamSettings["xhttpSettings"] = xhttp
	case "grpc":
		grpc := map[string]any{
			"serviceName": firstNonEmpty(params.Get("serviceName"), params.Get("path")),
		}
		if params.Get("mode") == "multi" {
			grpc["multiMode"] = true
		}
		streamSettings["grpcSettings"] = grpc
	}

	return map[string]any{
		"tag":      tag,
		"protocol": "vless",
		"settings": map[string]any{
			"vnext": []any{serverObj},
		},
		"streamSettings": streamSettings,
	}, nil
}

func ParseVlessMetadata(vlessURI string) (RelayProfile, error) {
	trimmed := strings.TrimSpace(vlessURI)
	if _, err := ParseVlessToOutbound(trimmed, "relay-hop"); err != nil {
		return RelayProfile{}, err
	}
	u, err := url.Parse(trimmed)
	if err != nil {
		return RelayProfile{}, err
	}
	host := u.Hostname()
	params := u.Query()
	network := strings.ToUpper(firstNonEmpty(params.Get("type"), "TCP"))
	security := strings.ToUpper(firstNonEmpty(params.Get("security"), "NONE"))
	remark := host
	if u.Fragment != "" {
		if decoded, err := url.PathUnescape(u.Fragment); err == nil && strings.TrimSpace(decoded) != "" {
			remark = strings.TrimSpace(decoded)
		} else {
			remark = u.Fragment
		}
	}
	return RelayProfile{
		ID:       newID(),
		Name:     remark,
		URI:      trimmed,
		Host:     host,
		Network:  network,
		Security: security,
	}, nil
}

func ExtractVlessLinks(rawText string) []string {
	trimmed := strings.TrimSpace(rawText)
	if trimmed == "" {
		return nil
	}
	var direct []string
	for _, line := range strings.Split(trimmed, "\n") {
		l := strings.TrimSpace(line)
		if strings.HasPrefix(strings.ToLower(l), "vless://") {
			direct = append(direct, l)
		}
	}
	if len(direct) > 0 {
		return direct
	}
	cleaned := strings.ReplaceAll(strings.ReplaceAll(trimmed, "\n", ""), "\r", "")
	decoded, err := base64.StdEncoding.DecodeString(cleaned)
	if err != nil {
		decoded, err = base64.RawStdEncoding.DecodeString(cleaned)
		if err != nil {
			decoded, err = base64.URLEncoding.DecodeString(cleaned)
			if err != nil {
				return nil
			}
		}
	}
	var out []string
	for _, line := range strings.Split(string(decoded), "\n") {
		l := strings.TrimSpace(line)
		if strings.HasPrefix(strings.ToLower(l), "vless://") {
			out = append(out, l)
		}
	}
	return out
}

func firstNonEmpty(vals ...string) string {
	for _, v := range vals {
		if strings.TrimSpace(v) != "" {
			return v
		}
	}
	return ""
}
