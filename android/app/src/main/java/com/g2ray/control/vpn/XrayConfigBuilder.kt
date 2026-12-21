package com.g2ray.control.vpn

import org.json.JSONArray
import org.json.JSONObject

data class G2RayNodeConfig(
    val domain: String,
    val uuid: String,
    val xhttpMode: String = "packet-up"
)

object XrayConfigBuilder {

    const val SOCKS_PORT = 10808
    const val HTTP_PORT = 10809

    fun buildConfig(
        codespaceDomain: String,
        codespaceUuid: String,
        useRelay: Boolean,
        relayVlessUri: String?,
        allowLan: Boolean = true
    ): Result<String> = buildBalancedConfig(
        nodes = listOf(G2RayNodeConfig(codespaceDomain, codespaceUuid)),
        useRelay = useRelay,
        relayVlessUri = relayVlessUri,
        allowLan = allowLan
    )

    fun buildBalancedConfig(
        nodes: List<G2RayNodeConfig>,
        useRelay: Boolean,
        relayVlessUri: String?,
        allowLan: Boolean = true
    ): Result<String> = runCatching {
        require(nodes.isNotEmpty()) { "حداقل یک سرور برای اتصال لازم است" }

        val relayOutbound = if (useRelay && !relayVlessUri.isNullOrBlank()) {
            VlessUriParser.parseToOutbound(relayVlessUri, tag = "relay-hop").getOrThrow()
        } else {
            null
        }

        val isBalanced = nodes.size > 1
        val outbounds = JSONArray()

        nodes.forEachIndexed { idx, node ->
            val tag = if (isBalanced) "g2ray-exit-$idx" else "g2ray-exit"
            val exitObj = JSONObject().apply {
                put("tag", tag)
                put("protocol", "vless")
                put(
                    "settings",
                    JSONObject().put(
                        "vnext",
                        JSONArray().put(
                            JSONObject().apply {
                                put("address", node.domain)
                                put("port", 443)
                                put(
                                    "users",
                                    JSONArray().put(
                                        JSONObject().apply {
                                            put("id", node.uuid)
                                            put("encryption", "none")
                                            put("level", 8)
                                        }
                                    )
                                )
                            }
                        )
                    )
                )
                put(
                    "streamSettings",
                    JSONObject().apply {
                        put("network", "xhttp")
                        put("security", "tls")
                        put(
                            "tlsSettings",
                            JSONObject().apply {
                                put("serverName", node.domain)
                                put("fingerprint", "chrome")
                                put("alpn", JSONArray().put("h2").put("http/1.1"))
                            }
                        )
                        put(
                            "xhttpSettings",
                            JSONObject().apply {
                                put("host", node.domain)
                                put("path", "/")
                                put("mode", node.xhttpMode)
                                if (node.xhttpMode == "packet-up") {
                                    put(
                                        "extra",
                                        JSONObject().apply {
                                            put("scMinPostsIntervalMs", 1)
                                            put("scMaxEachPostBytes", 1000000)
                                        }
                                    )
                                }
                            }
                        )
                        if (relayOutbound != null) {
                            put("sockopt", JSONObject().put("dialerProxy", "relay-hop"))
                        }
                    }
                )
            }
            outbounds.put(exitObj)
        }

        if (relayOutbound != null) outbounds.put(relayOutbound)
        outbounds.put(
            JSONObject().apply {
                put("tag", "direct")
                put("protocol", "freedom")
                put(
                    "streamSettings",
                    JSONObject().put(
                        "sockopt",
                        JSONObject().put("domainStrategy", "UseIP")
                    )
                )
            }
        )

        val sniffing = JSONObject().apply {
            put("enabled", true)
            put("destOverride", JSONArray().put("http").put("tls").put("quic"))
        }

        val inbounds = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("tag", "tun-in")
                    put("protocol", "tun")
                    put(
                        "settings",
                        JSONObject().apply {
                            put("name", "xray0")
                            put("MTU", 1500)
                            put("userLevel", 8)
                        }
                    )
                    put("sniffing", sniffing)
                }
            )
            put(
                JSONObject().apply {
                    put("tag", "socks-in")
                    put("port", SOCKS_PORT)
                    put("listen", if (allowLan) "0.0.0.0" else "127.0.0.1")
                    put("protocol", "socks")
                    put(
                        "settings",
                        JSONObject().apply {
                            put("auth", "noauth")
                            put("udp", true)
                            put("userLevel", 8)
                        }
                    )
                    put("sniffing", sniffing)
                }
            )
            put(
                JSONObject().apply {
                    put("tag", "http-in")
                    put("port", HTTP_PORT)
                    put("listen", if (allowLan) "0.0.0.0" else "127.0.0.1")
                    put("protocol", "http")
                    put("settings", JSONObject().put("userLevel", 8))
                }
            )
        }

        val policy = JSONObject().apply {
            put(
                "levels",
                JSONObject().put(
                    "8",
                    JSONObject().apply {
                        put("handshake", 4)
                        put("connIdle", 300)
                        put("uplinkOnly", 1)
                        put("downlinkOnly", 1)
                    }
                )
            )
            put(
                "system",
                JSONObject().apply {
                    put("statsOutboundUplink", true)
                    put("statsOutboundDownlink", true)
                }
            )
        }

        val routing = JSONObject().apply {
            put("domainStrategy", "AsIs")
            val rule = JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().put("tun-in").put("socks-in").put("http-in"))
                if (isBalanced) put("balancerTag", "g2ray-balancer")
                else put("outboundTag", "g2ray-exit")
            }
            put("rules", JSONArray().put(rule))
            if (isBalanced) {
                put(
                    "balancers",
                    JSONArray().put(
                        JSONObject().apply {
                            put("tag", "g2ray-balancer")
                            put("selector", JSONArray().put("g2ray-exit-"))
                            put("strategy", JSONObject().put("type", "leastPing"))
                        }
                    )
                )
            }
        }

        JSONObject().apply {
            put("stats", JSONObject())
            put("log", JSONObject().put("loglevel", "warning"))
            put("policy", policy)
            put("inbounds", inbounds)
            put("outbounds", outbounds)
            put("routing", routing)
            if (isBalanced) {
                put(
                    "observatory",
                    JSONObject().apply {
                        put("subjectSelector", JSONArray().put("g2ray-exit-"))
                        put("probeURL", "https://www.google.com/generate_204")
                        put("probeInterval", "60s")
                        put("enableConcurrency", true)
                    }
                )
            }
        }.toString()
    }
}
