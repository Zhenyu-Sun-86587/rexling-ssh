# Connecting Rexling

Open **Settings → Connections → Remote hosts** and tap **+** to enter an SSH or HTTPS URL. The default uses your phone’s network, including an existing Tailscale VPN. Existing Go SSH and HTTPS servers keep working.

## Scan a Rex server QR code

On the server, run `rex server tailscale pair` to show its Tailscale address as a QR code. In Rexling, tap **Pair via QR Code** on the welcome screen or in **Remote Hosts → Add Remote Host**. Rexling tries to connect as soon as it reads the address.

For a tailnet address, Rexling uses its built-in Tailscale node when it is already signed in. Otherwise it uses the phone’s network or VPN. To configure built-in Tailscale before connecting or to retry with another network, use the form under **or**.

Rexling scans address QR codes. Rex’s one-time `rex://pair` links require a separate pairing transport.

## SSH

Enter `ssh://user@host`, optionally with a port (`ssh://user@host:2222`). The host needs Rex installed and an SSH server that permits Unix socket forwarding. Unless the remote `REX_AUTOSTART` setting disables it, Rexling can start that user’s Rex server when discovering its socket. Linux and macOS hosts are supported; Windows named-pipe hosts are not yet supported over SSH.

Import an OpenSSH or PEM private key in the server editor. Encrypted keys prompt for a passphrase during import. The imported key is stored encrypted using Android Keystore; its passphrase is not retained. This authenticates the SSH connection and does not provide SSH agent forwarding. Password authentication and OpenSSH user certificates are not supported.

For Tailscale SSH, leave the key unset. This works when the host accepts keyless authentication under its Tailscale SSH policy. Browser approval messages appear automatically, with Copy Message and Open Browser actions.

Before first connection, verify the displayed host fingerprint against the host. A changed key requires a new explicit trust decision. Removing a server removes its key assignment, but the key remains available in the SSH key library.

An explicit remote Rex socket can be specified as a URL path, such as `ssh://user@host/tmp/rex.sock`. Otherwise Rexling uses Rex’s CLI to discover the socket. A missing Rex installation is reported rather than installed automatically.

### SSH jump host

In **Add remote host**, you can set up **SSH jump host** before entering the target address. Tap **Add jump host** or, if you already have hosts, **Choose a saved SSH host** to select a direct SSH login or add a new gateway.

For a new gateway, enter `ssh://user@gateway`, choose its network and SSH key, then tap **Save only**. Rexling saves it under **SSH jump hosts** and returns to your draft with the gateway selected. Enter `ssh://user@target` and choose the target’s own key under **Advanced**. The gateway doesn’t need Rex installed, but its SSH server must allow TCP forwarding to the target’s SSH port.

The gateway and target authenticate separately and both host keys must be verified. Rex is discovered or started only on the target. Only one jump is supported; if it fails, Rexling does not fall back to direct SSH. To remove a jump, open the picker and select **Use direct SSH** before forgetting the gateway.

### Upgrading an old Rust SSH profile

Old Rust SSH entries, including jump-only hosts, are marked **Setup required** and never reconnect automatically. Tap one to edit its URL and select a route and key. The old SSH credentials and fingerprints are not imported. To restore a jump route, save the jump host first, then select it in the target’s editor.

## Built-in Tailscale and Headscale

Open **Settings → Connections → Network** to manage built-in Tailscale. In the host editor, open **Advanced** to choose a saved connection or sign in to another tailnet. A target reached via SSH uses the jump host’s network. You do not need the Tailscale VPN app. Your tailnet’s access rules still apply.

Leave Control server blank for Tailscale, or enter your Headscale server’s HTTP(S) URL. Each control server retains its own private sign-in state when switching. HTTPS must use a certificate trusted by the phone; certificate checks are not bypassed.

With built-in Tailscale on, Rexling’s SSH and HTTPS connections use it. Use a tailnet short name, full DNS name, or IP address. Active peer routes are listed as direct, peer relay or Tailscale relay. Existing terminal connections reconnect after changing network settings; active uploads and forwards may need restarting.

Turn built-in Tailscale off to return to the phone’s existing network or VPN. No reverse forwarding or exit-node setup is included.

## Open terminal links through Rex

Tap a link such as `http://worker:8888/lab` and choose **Forward via [server name]**. The Rex server resolves and connects to `worker`, so the phone only needs to reach Rex. If the link names the Rex machine but the service listens only on that machine's loopback interface, choose **Server localhost**. **Open directly** sends the original link to the phone's browser.

Localhost links forward automatically. Links on a nonstandard port that match the saved Rex server hostname also use the server's localhost. To choose another route or forward a web link on a standard port, long-press it and choose **Forward via Rex**.

Use **Remember** to reuse the selected route for that host and port on the current Rex server. Long-press the link and choose **Forward via Rex** to change the route or uncheck **Remember**.

The browser opens a phone-local address. Sites that require their original hostname for HTTPS certificates or virtual hosting may fail through a TCP forward.
