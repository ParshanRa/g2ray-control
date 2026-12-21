package main

import (
	"fmt"
	"strings"
)

type GitHubAccount struct {
	ID       string `json:"id"`
	Label    string `json:"label"`
	Username string `json:"username"`
	Token    string `json:"token"`
}

type PublicAccount struct {
	ID       string `json:"id"`
	Label    string `json:"label"`
	Username string `json:"username"`
	HasToken bool   `json:"hasToken"`
}

type CodespaceRegion struct {
	Geo     string `json:"geo"`
	LabelFa string `json:"labelFa"`
	Flag    string `json:"flag"`
}

var AllRegions = []CodespaceRegion{
	{Geo: "EuropeWest", LabelFa: "اروپا (هلند)", Flag: "🇳🇱"},
	{Geo: "UsEast", LabelFa: "آمریکا (شرق)", Flag: "🇺🇸"},
	{Geo: "UsWest", LabelFa: "آمریکا (غرب)", Flag: "🇺🇸"},
	{Geo: "SoutheastAsia", LabelFa: "آسیا (سنگاپور)", Flag: "🇸🇬"},
}

func RegionFromLocation(loc string) *CodespaceRegion {
	l := strings.ToLower(strings.TrimSpace(loc))
	switch {
	case strings.Contains(l, "europe"):
		r := AllRegions[0]
		return &r
	case strings.Contains(l, "useast") || strings.Contains(l, "eastus") || strings.Contains(l, "us east"):
		r := AllRegions[1]
		return &r
	case strings.Contains(l, "uswest") || strings.Contains(l, "westus") || strings.Contains(l, "us west"):
		r := AllRegions[2]
		return &r
	case strings.Contains(l, "southeastasia") || strings.Contains(l, "asia") || strings.Contains(l, "singapore"):
		r := AllRegions[3]
		return &r
	default:
		return nil
	}
}

type CodespaceInfo struct {
	Name               string           `json:"name"`
	DisplayName        string           `json:"displayName"`
	RepoFullName       string           `json:"repoFullName"`
	State              string           `json:"state"`
	CPUs               int              `json:"cpus"`
	MemoryGB           int              `json:"memoryGb"`
	StorageGB          int              `json:"storageGb"`
	IdleTimeoutMinutes int              `json:"idleTimeoutMinutes"`
	LastUsedAt         string           `json:"lastUsedAt,omitempty"`
	Location           string           `json:"location"`
	Domain             string           `json:"domain"`
	IsAvailable        bool             `json:"isAvailable"`
	IsShutdown         bool             `json:"isShutdown"`
	IsTransitioning    bool             `json:"isTransitioning"`
	Region             *CodespaceRegion `json:"region,omitempty"`
	HasSavedUUID       bool             `json:"hasSavedUuid,omitempty"`
}

func (c *CodespaceInfo) PopulateComputed() {
	c.Domain = fmt.Sprintf("%s-8080.app.github.dev", c.Name)
	st := strings.ToLower(c.State)
	c.IsAvailable = st == "available"
	c.IsShutdown = st == "shutdown" || st == "stopped"
	c.IsTransitioning = st == "starting" || st == "stopping" || st == "rebuilding" || st == "provisioning" || st == "queued"
	c.Region = RegionFromLocation(c.Location)
}

type RepoXrayMeta struct {
	UUID       string
	ServerMode string
}

type UsageInfo struct {
	UsedCoreHours  float64 `json:"usedCoreHours"`
	LimitCoreHours float64 `json:"limitCoreHours"`
	Source         string  `json:"source"` // "github_api" | "local_estimate"
	ActiveCores    int     `json:"activeCores"`
}

type PortCheckResult struct {
	Status  string `json:"status"` // "ready" | "private" | "unreachable"
	Message string `json:"message,omitempty"`
}

type RelayProfile struct {
	ID       string `json:"id"`
	Name     string `json:"name"`
	URI      string `json:"uri"`
	Host     string `json:"host"`
	Network  string `json:"network"`
	Security string `json:"security"`
}

type PublicIPInfo struct {
	IP          string `json:"ip"`
	CountryCode string `json:"countryCode"`
	CountryFlag string `json:"countryFlag"`
}

type BalancerMode string

const (
	BalancerSingle     BalancerMode = "SINGLE"
	BalancerSmartQuota BalancerMode = "SMART_QUOTA"
	BalancerMultiXray  BalancerMode = "MULTI_XRAY"
)

type AppSettings struct {
	RelayEnabled         bool         `json:"relayEnabled"`
	AutoStopOnDisconnect bool         `json:"autoStopOnDisconnect"`
	GraceStopMinutes     int          `json:"graceStopMinutes"`
	BalancerMode         BalancerMode `json:"balancerMode"`
	BalancerSelectedKeys []string     `json:"balancerSelectedKeys"`
	XhttpMode            string       `json:"xhttpMode"`
	AllowLan             bool         `json:"allowLan"`
	SystemProxyEnabled   bool         `json:"systemProxyEnabled"`
	TunMode              bool         `json:"tunMode"`
}

type VpnStatus string

const (
	StatusDisconnected       VpnStatus = "DISCONNECTED"
	StatusStartingCodespace  VpnStatus = "STARTING_CODESPACE"
	StatusConnecting         VpnStatus = "CONNECTING"
	StatusConnected          VpnStatus = "CONNECTED"
	StatusStopping           VpnStatus = "STOPPING"
)

type VpnStateSnapshot struct {
	Status                   VpnStatus `json:"status"`
	ActiveCodespaceName      string    `json:"activeCodespaceName,omitempty"`
	ActiveDomain             string    `json:"activeDomain,omitempty"`
	StatusMessage            string    `json:"statusMessage,omitempty"`
	LastError                string    `json:"lastError,omitempty"`
	PingMs                   *int64    `json:"pingMs"`
	IsPinging                bool      `json:"isPinging"`
	UplinkBytesPerSec        int64     `json:"uplinkBytesPerSec"`
	DownlinkBytesPerSec      int64     `json:"downlinkBytesPerSec"`
	TotalUplinkBytes         int64     `json:"totalUplinkBytes"`
	TotalDownlinkBytes       int64     `json:"totalDownlinkBytes"`
	PendingStopAtMillis      *int64    `json:"pendingStopAtMillis"`
	PendingStopCodespaceName string    `json:"pendingStopCodespaceName,omitempty"`
	SystemProxyActive        bool      `json:"systemProxyActive"`
	TunActive                bool      `json:"tunActive"`
	LanActive                bool      `json:"lanActive"`
	SocksPort                int       `json:"socksPort"`
	HTTPPort                 int       `json:"httpPort"`
}

type NodeInput struct {
	Token         string
	CodespaceName string
	RepoFullName  string
	Domain        string
	KnownUUID     string
}

type G2RayNodeConfig struct {
	Domain    string
	UUID      string
	XhttpMode string
}
