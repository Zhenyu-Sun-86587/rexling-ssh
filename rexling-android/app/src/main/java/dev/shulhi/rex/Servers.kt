package dev.shulhi.rex

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.UUID

enum class ServerIcon(val key: String,val label: String) {
    GLOBE("globe","Globe"),SERVER("server","Server"),CLOUD("cloud","Cloud"),MACBOOK("macbook","MacBook"),
    MAC_MINI("mac-mini","Mac mini"),MAC_STUDIO("mac-studio","Mac Studio"),DESKTOP("desktop","Desktop");
    companion object {fun decode(value: String?)=entries.firstOrNull {it.key==value} ?: GLOBE}
}

internal enum class ServerNetworkRoute(val key: String,val label: String) {
    PHONE("phone","Phone network / VPN"),BUILTIN("builtin","Built-in Tailscale");
    companion object {fun decode(value: String?)=entries.firstOrNull {it.key==value} ?: PHONE}
}

data class ServerProfile(val id: String,val label: String,val endpoint: String,val icon: ServerIcon=ServerIcon.GLOBE,val needsSshSetup: Boolean=false,val relayOnly: Boolean=false) {
    val canConnect: Boolean get()=!needsSshSetup && !relayOnly
    companion object {
        val Empty=ServerProfile("__empty__","No remote host","")
        fun create(label: String,endpoint: String,id: String=UUID.randomUUID().toString(),icon: ServerIcon=ServerIcon.GLOBE): ServerProfile {
            val normalized=normalizeEndpoint(endpoint)
            val name=label.trim().ifEmpty {URI(normalized).host.substringBefore('.')}
            require(name.length<=64) {"Use a server name of at most 64 characters"}
            require(name.none {it.isISOControl()}) {"Use a single-line server name"}
            return ServerProfile(id,name,normalized,icon)
        }
        fun normalizeEndpoint(value: String): String {
            val uri=runCatching {URI(value.trim())}.getOrElse {throw IllegalArgumentException("Enter a complete server URL")}
            val scheme=uri.scheme?.lowercase(Locale.ROOT)
            require(scheme in listOf("https","http","wss","ws","ssh") && !uri.host.isNullOrBlank()) {"Enter an HTTP(S), WS(S), or ssh://user@host URL"}
            require((if(scheme=="ssh") !uri.rawUserInfo.isNullOrEmpty() && !uri.rawUserInfo.contains(":") else uri.rawUserInfo==null) && uri.rawQuery==null && uri.rawFragment==null) {"Use the server URL without credentials, query or fragment"}
            require(scheme=="ssh" || uri.path.isNullOrEmpty() || uri.path=="/") {"Use the server's root URL"}
            val port=if((scheme in listOf("https","wss") && uri.port==443) || (scheme in listOf("http","ws") && uri.port==80) || (scheme=="ssh" && uri.port==22)) -1 else uri.port
            require(port in -1..65535 && port!=0) {"Enter a valid server port"}
            return URI(scheme,if(scheme=="ssh") uri.userInfo else null,uri.host.lowercase(Locale.ROOT),port,if(scheme=="ssh") uri.path.takeUnless {it=="/"} else null,null,null).toASCIIString()
        }
    }
}

internal fun scannedServerAddress(payload: String): String? {
    val text=payload.trim()
    if(text.length>2048) return null
    val scheme=text.substringBefore(':')
    if(!scheme.equals("https",ignoreCase=true) && !scheme.equals("http",ignoreCase=true)) return null
    return runCatching {ServerProfile.normalizeEndpoint(text)}.getOrNull()
}

object SavedServers {
    fun decode(text: String?,legacyEndpoint: String): List<ServerProfile> {
        fun legacy() = runCatching {listOf(ServerProfile.create("Rex server",legacyEndpoint,"legacy"))}.getOrDefault(emptyList())
        if(text==null) return legacy()
        return runCatching {
            val array=JSONArray(text)
            (0 until array.length()).mapNotNull { index -> runCatching {
                val item=array.getJSONObject(index)
                // Never treat an old Rust profile as a direct Go connection on upgrade.
                val requiresSetup=!item.isNull("ssh") || item.optBoolean("jumpOnly") || item.optBoolean("needsSshSetup")
                ServerProfile.create(item.optString("label"),item.getString("endpoint"),item.getString("id"),ServerIcon.decode(item.optString("icon")))
                    .copy(needsSshSetup=requiresSetup,relayOnly=item.optBoolean("relayOnly"))
            }.getOrNull() }.distinctBy {it.id}
        }.getOrElse {legacy()}
    }
    fun encode(servers: List<ServerProfile>): String = JSONArray(servers.map {server->
        JSONObject().put("id",server.id).put("label",server.label).put("endpoint",server.endpoint).put("icon",server.icon.key).apply {
            if(server.needsSshSetup) put("needsSshSetup",true)
            if(server.relayOnly) put("relayOnly",true)
        }
    }).toString()
}

/** Login aliases or distinct socket paths on the same SSH server aren't separate hops. */
internal fun sameSshHost(first: String,second: String): Boolean {
    val a=URI(first);val b=URI(second)
    fun port(uri: URI)=if(uri.port==-1) 22 else uri.port
    return a.host.equals(b.host,ignoreCase=true) && port(a)==port(b)
}

internal sealed interface ServerUrlCheck {
    data object Editing: ServerUrlCheck
    data object Checking: ServerUrlCheck
    data object VerifySshHost: ServerUrlCheck
    data object SshHostKeyChanged: ServerUrlCheck
    data object LocalNetworkPermission: ServerUrlCheck
    data class Reachable(val version: String): ServerUrlCheck
    data class Error(val reason: String): ServerUrlCheck
}

internal fun serverCheckFailureState(error: String): ServerUrlCheck = when {
    "SSH probe requires host verification" in error -> ServerUrlCheck.VerifySshHost
    "SSH probe detected a changed host key" in error -> ServerUrlCheck.SshHostKeyChanged
    else -> ServerUrlCheck.Error(serverCheckFailure(error))
}

internal fun serverCheckFailure(error: String): String {
    val message=error.lowercase(java.util.Locale.ROOT)
    return when {
        "rex is not running" in message -> "Rex is not running on the SSH host"
        "unable to authenticate" in message -> "SSH authentication failed"
        "connection refused" in message -> "Connection refused"
        "connection reset" in message -> "The connection was reset"
        "connection closed" in message || "unexpected eof" in message || message.endsWith(": eof") ||
            message=="eof" -> "The host closed the connection"
        "no route to host" in message || "network is unreachable" in message -> "Host unreachable"
        "timeout" in message || "timed out" in message || "deadline exceeded" in message -> "Timeout"
        "certificate" in message -> "TLS certificate check failed"
        "no such host" in message || "name resolution" in message -> "Host not found"
        "http error: 401" in message || "http error: 403" in message -> "Access denied"
        "did not negotiate" in message || "http error: 404" in message -> "Rex endpoint not found"
        else -> "Connection failed"
    }
}

internal fun serverCheckAdvice(reason: String): String = when(reason) {
    "Rex is not running on the SSH host" -> "Start Rex on the host, then retry the check."
    "SSH authentication failed" -> "Check the SSH username and the key selected under Advanced."
    "Connection refused" -> "Check the port and make sure the service is running on the host."
    "The connection was reset", "The host closed the connection" -> "Check the port and confirm the host accepts connections from this device."
    "Host not found" -> "Check the host name and your network or VPN."
    "TLS certificate check failed" -> "Check that the address matches the host’s certificate."
    "Rex endpoint not found" -> "Use the address shown in Rex’s Tailscale settings."
    "Connect to built-in Tailscale first" -> "Sign in to Tailscale, then check this address again."
    else -> "Check the address and your network or VPN, then retry the check."
}

data class ServerStatus(val phase: String="disconnected",val error: String="",val version: String="") {
    val connected: Boolean get()=phase=="connected"
    val maintained: Boolean get()=phase in listOf("connected","connecting","reconnecting","paused")
}

/** Raw IPv6 is always a whole address; only brackets or a single colon carry a port. */
internal data class SshAddress(val host: String,val port: Int) {
    companion object {
        fun parse(value: String,defaultPort: Int=22): SshAddress {
            val text=value.trim()
            require(text.isNotEmpty() && text.none {it.isWhitespace() || it in "/?#@"}) {"Enter a hostname or IPv4/IPv6 address"}
            val host: String
            val port: Int
            if(text.startsWith("[")) {
                val end=text.indexOf(']');require(end>1) {"Close the IPv6 address bracket"}
                host=text.substring(1,end)
                val suffix=text.substring(end+1)
                require(suffix.isEmpty() || suffix.matches(Regex(":[0-9]+"))) {"Use [IPv6]:port"}
                port=if(suffix.isEmpty()) defaultPort else suffix.drop(1).toIntOrNull() ?: error("Invalid SSH port")
            } else if(text.count {it==':'}==1) {
                host=text.substringBefore(':');port=text.substringAfter(':').toIntOrNull() ?: error("Invalid SSH port")
            } else {host=text;port=defaultPort}
            require(port in 1..65535) {"SSH port must be between 1 and 65535"}
            val uri=URI("ssh",null,host,port,null,null,null)
            require(!uri.host.isNullOrBlank()) {"Invalid SSH host"}
            return SshAddress(host.lowercase(Locale.ROOT),port)
        }
    }
}

/** Materialize legacy app-wide routing once; all subsequent choices belong to endpoints. */
internal fun migratedServerRoutes(routes: JSONObject,endpoints: List<String>,legacyBuiltIn: Boolean): JSONObject {
    val result=JSONObject(routes.toString())
    endpoints.forEach {endpoint->
        if(result.optString(endpoint) !in listOf("phone","builtin")) result.put(endpoint,if(legacyBuiltIn) "builtin" else "phone")
    }
    return result
}
