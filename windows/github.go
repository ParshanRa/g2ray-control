package main

import (
	"bytes"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"strings"
	"time"
)

type GitHubClient struct {
	httpClient       *http.Client
	noRedirectClient *http.Client
}

func NewGitHubClient() *GitHubClient {
	directTransport := &http.Transport{
		Proxy:               nil, // Explicitly ignore HTTP_PROXY / HTTPS_PROXY env vars
		ForceAttemptHTTP2:   true,
		TLSHandshakeTimeout: 10 * time.Second,
		IdleConnTimeout:     60 * time.Second,
	}
	return &GitHubClient{
		httpClient: &http.Client{
			Timeout:   20 * time.Second,
			Transport: directTransport,
		},
		noRedirectClient: &http.Client{
			Timeout:   12 * time.Second,
			Transport: directTransport,
			CheckRedirect: func(req *http.Request, via []*http.Request) error {
				return http.ErrUseLastResponse
			},
		},
	}
}

func (g *GitHubClient) newReq(method, rawURL, token string, body any) (*http.Request, error) {
	var reader io.Reader
	if body != nil {
		b, err := json.Marshal(body)
		if err != nil {
			return nil, err
		}
		reader = bytes.NewReader(b)
	}
	req, err := http.NewRequest(method, rawURL, reader)
	if err != nil {
		return nil, err
	}
	req.Header.Set("Authorization", "Bearer "+strings.TrimSpace(token))
	req.Header.Set("Accept", "application/vnd.github+json")
	req.Header.Set("X-GitHub-Api-Version", "2022-11-28")
	req.Header.Set("User-Agent", "G2Ray-Control-Windows/1.0")
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	return req, nil
}

func parseGitHubMsg(body []byte) string {
	var m struct {
		Message string `json:"message"`
	}
	_ = json.Unmarshal(body, &m)
	return m.Message
}

func (g *GitHubClient) ValidateToken(token string) (string, error) {
	req, err := g.newReq("GET", "https://api.github.com/user", token, nil)
	if err != nil {
		return "", err
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(resp.Body)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		msg := firstNonEmpty(parseGitHubMsg(data), fmt.Sprintf("HTTP %d", resp.StatusCode))
		if resp.StatusCode == 401 {
			return "", fmt.Errorf("توکن نامعتبر یا منقضی شده است (%s)", msg)
		}
		return "", fmt.Errorf("خطای گیت‌هاب: %s", msg)
	}
	var out struct {
		Login string `json:"login"`
	}
	if err := json.Unmarshal(data, &out); err != nil || strings.TrimSpace(out.Login) == "" {
		return "", errors.New("نام کاربری از گیت‌هاب دریافت نشد")
	}
	return out.Login, nil
}

type ghCodespaceRaw struct {
	Name        string `json:"name"`
	DisplayName string `json:"display_name"`
	State       string `json:"state"`
	LastUsedAt  string `json:"last_used_at"`
	Location    string `json:"location"`
	IdleTimeout int    `json:"idle_timeout_minutes"`
	Repository  struct {
		FullName string `json:"full_name"`
	} `json:"repository"`
	Machine struct {
		CPUs    int   `json:"cpus"`
		Memory  int64 `json:"memory_in_bytes"`
		Storage int64 `json:"storage_in_bytes"`
	} `json:"machine"`
}

func (r ghCodespaceRaw) toInfo() CodespaceInfo {
	disp := r.DisplayName
	if strings.TrimSpace(disp) == "" {
		disp = r.Name
	}
	cpus := r.Machine.CPUs
	if cpus <= 0 {
		cpus = 2
	}
	idle := r.IdleTimeout
	if idle <= 0 {
		idle = 30
	}
	st := r.State
	if st == "" {
		st = "Unknown"
	}
	c := CodespaceInfo{
		Name:               r.Name,
		DisplayName:        disp,
		RepoFullName:       r.Repository.FullName,
		State:              st,
		CPUs:               cpus,
		MemoryGB:           int(r.Machine.Memory / (1024 * 1024 * 1024)),
		StorageGB:          int(r.Machine.Storage / (1024 * 1024 * 1024)),
		IdleTimeoutMinutes: idle,
		LastUsedAt:         r.LastUsedAt,
		Location:           r.Location,
	}
	c.PopulateComputed()
	return c
}

func (g *GitHubClient) ListCodespaces(token string) ([]CodespaceInfo, error) {
	req, err := g.newReq("GET", "https://api.github.com/user/codespaces", token, nil)
	if err != nil {
		return nil, err
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(resp.Body)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		msg := firstNonEmpty(parseGitHubMsg(data), fmt.Sprintf("HTTP %d", resp.StatusCode))
		return nil, fmt.Errorf("خطا در دریافت لیست: %s", msg)
	}
	var root struct {
		Codespaces []ghCodespaceRaw `json:"codespaces"`
	}
	if err := json.Unmarshal(data, &root); err != nil {
		return nil, err
	}
	out := make([]CodespaceInfo, 0, len(root.Codespaces))
	for _, item := range root.Codespaces {
		out = append(out, item.toInfo())
	}
	return out, nil
}

func (g *GitHubClient) GetCodespace(token, name string) (CodespaceInfo, error) {
	req, err := g.newReq("GET", "https://api.github.com/user/codespaces/"+name, token, nil)
	if err != nil {
		return CodespaceInfo{}, err
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return CodespaceInfo{}, err
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(resp.Body)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		msg := firstNonEmpty(parseGitHubMsg(data), fmt.Sprintf("HTTP %d", resp.StatusCode))
		return CodespaceInfo{}, fmt.Errorf("خطا در دریافت وضعیت: %s", msg)
	}
	var item ghCodespaceRaw
	if err := json.Unmarshal(data, &item); err != nil {
		return CodespaceInfo{}, err
	}
	return item.toInfo(), nil
}

func (g *GitHubClient) StartCodespace(token, name string) error {
	req, err := g.newReq("POST", "https://api.github.com/user/codespaces/"+name+"/start", token, map[string]any{})
	if err != nil {
		return err
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(resp.Body)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		msg := firstNonEmpty(parseGitHubMsg(data), fmt.Sprintf("HTTP %d", resp.StatusCode))
		return fmt.Errorf("روشن نشد: %s", msg)
	}
	return nil
}

func (g *GitHubClient) StopCodespace(token, name string) error {
	req, err := g.newReq("POST", "https://api.github.com/user/codespaces/"+name+"/stop", token, map[string]any{})
	if err != nil {
		return err
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(resp.Body)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		msg := firstNonEmpty(parseGitHubMsg(data), fmt.Sprintf("HTTP %d", resp.StatusCode))
		return fmt.Errorf("خاموش نشد: %s", msg)
	}
	return nil
}

func (g *GitHubClient) DeleteCodespace(token, name string) error {
	req, err := g.newReq("DELETE", "https://api.github.com/user/codespaces/"+name, token, nil)
	if err != nil {
		return err
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(resp.Body)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		msg := firstNonEmpty(parseGitHubMsg(data), fmt.Sprintf("HTTP %d", resp.StatusCode))
		return fmt.Errorf("خطا در حذف سرور: %s", msg)
	}
	return nil
}

func (g *GitHubClient) FetchRepoXrayMeta(token, repoFullName string) RepoXrayMeta {
	if strings.TrimSpace(repoFullName) == "" {
		return RepoXrayMeta{}
	}
	req, err := g.newReq("GET", "https://api.github.com/repos/"+repoFullName+"/contents/.devcontainer/config.json", token, nil)
	if err != nil {
		return RepoXrayMeta{}
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return RepoXrayMeta{}
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return RepoXrayMeta{}
	}
	var fileObj struct {
		Content string `json:"content"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&fileObj); err != nil {
		return RepoXrayMeta{}
	}
	encoded := strings.ReplaceAll(strings.ReplaceAll(fileObj.Content, "\n", ""), "\r", "")
	decoded, err := base64.StdEncoding.DecodeString(encoded)
	if err != nil {
		return RepoXrayMeta{}
	}
	var cfg struct {
		Inbounds []struct {
			Settings struct {
				Clients []struct {
					ID string `json:"id"`
				} `json:"clients"`
			} `json:"settings"`
			StreamSettings struct {
				XhttpSettings struct {
					Mode string `json:"mode"`
				} `json:"xhttpSettings"`
			} `json:"streamSettings"`
		} `json:"inbounds"`
	}
	if err := json.Unmarshal(decoded, &cfg); err != nil || len(cfg.Inbounds) == 0 {
		return RepoXrayMeta{}
	}
	meta := RepoXrayMeta{
		ServerMode: strings.TrimSpace(cfg.Inbounds[0].StreamSettings.XhttpSettings.Mode),
	}
	if len(cfg.Inbounds[0].Settings.Clients) > 0 {
		uid := strings.TrimSpace(cfg.Inbounds[0].Settings.Clients[0].ID)
		if uid != "" && !strings.Contains(strings.ToUpper(uid), "YOUR_") {
			meta.UUID = uid
		}
	}
	return meta
}

func (g *GitHubClient) FetchMonthlyUsage(token, username string) (float64, bool) {
	monthPrefix := time.Now().Format("2006-01")
	req, err := g.newReq("GET", "https://api.github.com/users/"+username+"/settings/billing/usage?product=codespaces", token, nil)
	if err != nil {
		return 0, false
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return 0, false
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return 0, false
	}
	var payload struct {
		UsageItems []struct {
			Date     string  `json:"date"`
			Product  string  `json:"product"`
			SKU      string  `json:"sku"`
			UnitType string  `json:"unitType"`
			Quantity float64 `json:"quantity"`
		} `json:"usageItems"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&payload); err != nil || payload.UsageItems == nil {
		return 0, false
	}
	total := 0.0
	for _, it := range payload.UsageItems {
		if it.Date != "" && !strings.HasPrefix(it.Date, monthPrefix) {
			continue
		}
		prod := strings.ToLower(it.Product)
		sku := strings.ToLower(it.SKU)
		unit := strings.ToLower(it.UnitType)
		if (strings.Contains(prod, "codespace") || strings.Contains(sku, "codespace")) &&
			(strings.Contains(unit, "hour") || strings.Contains(sku, "core") || strings.Contains(sku, "compute")) {
			total += it.Quantity
		}
	}
	return total, true
}

func (g *GitHubClient) CheckPort8080(codespaceName string) PortCheckResult {
	req, err := http.NewRequest("GET", fmt.Sprintf("https://%s-8080.app.github.dev/", codespaceName), nil)
	if err != nil {
		return PortCheckResult{Status: "unreachable", Message: err.Error()}
	}
	resp, err := g.noRedirectClient.Do(req)
	if err != nil {
		return PortCheckResult{Status: "unreachable", Message: err.Error()}
	}
	defer resp.Body.Close()
	hasPadding := resp.Header.Get("X-Padding") != ""
	switch {
	case hasPadding || resp.StatusCode == 400 || (resp.StatusCode >= 200 && resp.StatusCode < 300):
		return PortCheckResult{Status: "ready"}
	case resp.StatusCode >= 300 && resp.StatusCode < 400:
		return PortCheckResult{Status: "private"}
	default:
		return PortCheckResult{Status: "unreachable", Message: fmt.Sprintf("HTTP %d", resp.StatusCode)}
	}
}

func (g *GitHubClient) FetchTextURL(rawURL string) (string, error) {
	req, err := http.NewRequest("GET", strings.TrimSpace(rawURL), nil)
	if err != nil {
		return "", err
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(resp.Body)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return "", fmt.Errorf("خطا در دریافت لینک (HTTP %d)", resp.StatusCode)
	}
	return string(data), nil
}

func (g *GitHubClient) FetchPublicIP(viaLocalProxy bool, httpPort int) *PublicIPInfo {
	c := g.httpClient
	if viaLocalProxy {
		proxyURL, _ := url.Parse(fmt.Sprintf("http://127.0.0.1:%d", httpPort))
		c = &http.Client{
			Timeout: 10 * time.Second,
			Transport: &http.Transport{
				Proxy: http.ProxyURL(proxyURL),
			},
		}
	}
	// Primary: ipwho.is
	if resp, err := c.Get("https://ipwho.is/"); err == nil {
		defer resp.Body.Close()
		if resp.StatusCode >= 200 && resp.StatusCode < 300 {
			var res struct {
				IP          string `json:"ip"`
				CountryCode string `json:"country_code"`
			}
			if json.NewDecoder(resp.Body).Decode(&res) == nil && strings.TrimSpace(res.IP) != "" {
				cc := strings.ToUpper(strings.TrimSpace(res.CountryCode))
				return &PublicIPInfo{
					IP:          strings.TrimSpace(res.IP),
					CountryCode: cc,
					CountryFlag: countryCodeToFlag(cc),
				}
			}
		}
	}
	// Fallback: api.ipify.org
	if resp, err := c.Get("https://api.ipify.org?format=json"); err == nil {
		defer resp.Body.Close()
		if resp.StatusCode >= 200 && resp.StatusCode < 300 {
			var res struct {
				IP string `json:"ip"`
			}
			if json.NewDecoder(resp.Body).Decode(&res) == nil && strings.TrimSpace(res.IP) != "" {
				return &PublicIPInfo{
					IP:          strings.TrimSpace(res.IP),
					CountryCode: "",
					CountryFlag: "🌐",
				}
			}
		}
	}
	return nil
}

func countryCodeToFlag(cc string) string {
	if len(cc) != 2 {
		return "🌐"
	}
	r1 := rune(cc[0]-'A') + 0x1F1E6
	r2 := rune(cc[1]-'A') + 0x1F1E6
	return string([]rune{r1, r2})
}

var repoNameSanitizer = regexp.MustCompile(`[^A-Za-z0-9._-]`)

func randomUUIDv4() string {
	b := newID() // 24 hex chars; combine two for UUIDv4
	raw := b + newID()
	return fmt.Sprintf("%s-%s-4%s-a%s-%s", raw[0:8], raw[8:12], raw[13:16], raw[17:20], raw[20:32])
}

func (g *GitHubClient) ProvisionPrivateCodespace(token, username, repoName, geo string, idleMinutes int) (CodespaceInfo, string, error) {
	cleanRepo := repoNameSanitizer.ReplaceAllString(strings.TrimSpace(repoName), "-")
	if cleanRepo == "" {
		return CodespaceInfo{}, "", errors.New("نام ریپوزیتوری معتبر نیست")
	}
	if geo == "" {
		geo = "EuropeWest"
	}
	if idleMinutes < 5 {
		idleMinutes = 30
	}
	generatedUUID := randomUUIDv4()

	// 1. Create private repo
	req, err := g.newReq("POST", "https://api.github.com/user/repos", token, map[string]any{
		"name":        cleanRepo,
		"private":     true,
		"auto_init":   true,
		"description": "Private G2Ray node",
	})
	if err != nil {
		return CodespaceInfo{}, "", err
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return CodespaceInfo{}, "", err
	}
	data, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		msg := firstNonEmpty(parseGitHubMsg(data), fmt.Sprintf("HTTP %d", resp.StatusCode))
		if resp.StatusCode == 403 || resp.StatusCode == 404 {
			return CodespaceInfo{}, "", fmt.Errorf("توکن برای ساخت ریپو به دسترسی repo نیاز دارد (%s)", msg)
		}
		return CodespaceInfo{}, "", fmt.Errorf("خطا در ساخت ریپو: %s", msg)
	}

	time.Sleep(1500 * time.Millisecond)

	setupSh := `#!/bin/sh
set -e

RELEASE="https://github.com/XTLS/Xray-core/releases/download/v26.3.27/Xray-linux-64.zip"
TMPDIR="$(mktemp -d)"

curl -sL "$RELEASE" -o "$TMPDIR/xray.zip"
unzip -q "$TMPDIR/xray.zip" -d "$TMPDIR"
install -m 755 "$TMPDIR/xray" /usr/local/bin/xray

rm -rf "$TMPDIR"
`
	configJSON := fmt.Sprintf(`{
  "log": {
    "loglevel": "warning"
  },
  "inbounds": [
    {
      "tag": "vless-in",
      "port": 8080,
      "protocol": "vless",
      "settings": {
        "clients": [
          {
            "id": "%s",
            "flow": ""
          }
        ],
        "decryption": "none"
      },
      "streamSettings": {
        "network": "xhttp",
        "xhttpSettings": {
          "mode": "auto",
          "path": "/"
        }
      }
    }
  ],
  "outbounds": [
    {
      "tag": "direct",
      "protocol": "freedom",
      "settings": {}
    }
  ]
}
`, generatedUUID)

	dockerfile := fmt.Sprintf(`FROM debian:bookworm-slim

ENV XRAY_VERSION=v26.3.27

COPY setup.sh /tmp/setup.sh
COPY config.json /etc/xray/g2ray.json

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
       bash curl wget unzip ca-certificates openssl \
    && rm -rf /var/lib/apt/lists/* \
    && chmod +x /tmp/setup.sh \
    && /tmp/setup.sh \
    && rm /tmp/setup.sh

RUN printf '#!/usr/bin/env bash\n\
if ! pgrep -x xray >/dev/null 2>&1; then\n\
  nohup /usr/local/bin/xray run -c /etc/xray/g2ray.json >/tmp/xray.log 2>&1 &\n\
fi\n\
sleep 2\n\
gh codespace ports visibility 8080:public -c "$CODESPACE_NAME" || true\n' > /usr/local/bin/start-g2ray.sh \
    && chmod +x /usr/local/bin/start-g2ray.sh

RUN echo 'printf "\n\033[1;32m[g2ray]\033[0m Domain: ${CODESPACE_NAME}-8080.app.github.dev\nConnection string:\nvless://%s@${CODESPACE_NAME}-8080.app.github.dev:443?encryption=none&security=tls&type=xhttp&mode=auto&sni=${CODESPACE_NAME}-8080.app.github.dev&host=${CODESPACE_NAME}-8080.app.github.dev&path=%%%%2F#g2ray\n"' >> /etc/bash.bashrc

EXPOSE 8080
`, generatedUUID)

	devcontainerJSON := `{
  "name": "g2ray",
  "build": {
    "dockerfile": "Dockerfile",
    "context": "."
  },
  "features": {
    "ghcr.io/devcontainers/features/common-utils:2": {
      "installZsh": false
    },
    "ghcr.io/devcontainers/features/github-cli:1": {
      "version": "latest"
    }
  },
  "postStartCommand": "bash /usr/local/bin/start-g2ray.sh",
  "portsAttributes": {
    "8080": {
      "label": "g2ray",
      "protocol": "http",
      "onAutoForward": "silent"
    }
  },
  "forwardPorts": [8080],
  "hostRequirements": {
    "cpus": 2
  }
}
`

	files := []struct{ path, content string }{
		{".devcontainer/setup.sh", setupSh},
		{".devcontainer/config.json", configJSON},
		{".devcontainer/Dockerfile", dockerfile},
		{".devcontainer/devcontainer.json", devcontainerJSON},
	}
	for _, f := range files {
		encoded := base64.StdEncoding.EncodeToString([]byte(f.content))
		putReq, err := g.newReq(
			"PUT",
			fmt.Sprintf("https://api.github.com/repos/%s/%s/contents/%s", username, cleanRepo, f.path),
			token,
			map[string]any{
				"message": "chore: add " + f.path,
				"content": encoded,
			},
		)
		if err != nil {
			return CodespaceInfo{}, "", err
		}
		putResp, err := g.httpClient.Do(putReq)
		if err != nil {
			return CodespaceInfo{}, "", err
		}
		putBody, _ := io.ReadAll(putResp.Body)
		putResp.Body.Close()
		if putResp.StatusCode < 200 || putResp.StatusCode >= 300 {
			msg := firstNonEmpty(parseGitHubMsg(putBody), fmt.Sprintf("HTTP %d", putResp.StatusCode))
			return CodespaceInfo{}, "", fmt.Errorf("خطا در آپلود %s: %s", f.path, msg)
		}
	}

	cs, err := g.CreateCodespaceInExistingRepo(token, username+"/"+cleanRepo, geo, idleMinutes)
	if err != nil {
		return CodespaceInfo{}, "", err
	}
	return cs, generatedUUID, nil
}

func (g *GitHubClient) CreateCodespaceInExistingRepo(token, repoFullName, geo string, idleMinutes int) (CodespaceInfo, error) {
	if geo == "" {
		geo = "EuropeWest"
	}
	if idleMinutes < 5 {
		idleMinutes = 30
	}
	req, err := g.newReq("POST", fmt.Sprintf("https://api.github.com/repos/%s/codespaces", repoFullName), token, map[string]any{
		"ref":                  "main",
		"geo":                  geo,
		"idle_timeout_minutes": idleMinutes,
	})
	if err != nil {
		return CodespaceInfo{}, err
	}
	resp, err := g.httpClient.Do(req)
	if err != nil {
		return CodespaceInfo{}, err
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(resp.Body)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		msg := firstNonEmpty(parseGitHubMsg(data), fmt.Sprintf("HTTP %d", resp.StatusCode))
		return CodespaceInfo{}, fmt.Errorf("خطا در ساخت Codespace: %s", msg)
	}
	var item ghCodespaceRaw
	if err := json.Unmarshal(data, &item); err != nil {
		return CodespaceInfo{}, err
	}
	return item.toInfo(), nil
}
