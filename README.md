# NTunnel

NTunnel is an easy to use network tunnel that can forward **TCP** and **UDP** traffic in two directions:

- **Forward (traditional):** Expose a remote service on a local port.
  - *Example:* Connect to a remote database or internal service over `localhost` without exposing it publicly.
- **Reverse:** Expose a local service on a remote server port.
  - *Example:* Share a local web server, game server, or service running behind **NAT** or a firewall by binding a port on a reachable remote server.
 
### Java 21 is required to run this program.

### Grab the latest release here
https://github.com/I-love-marsh-mellos/ntunnel/releases/tag/stable
or download with terminal
```
curl https://github.com/I-love-marsh-mellos/ntunnel/releases/download/stable/ntunnel-v1.0-full.jar -o ntunnel-v1.0-full.jar
```

## See it in action
![Image of NTunnel forwarding a minecraft server](image/img.png)
> **Disclaimer:** Disclaimer: NTunnel is a general-purpose networking tool and an independent project. Any third-party product or game names mentioned in examples (such as Minecraft) are trademarks of their respective owners and do not imply affiliation or endorsement.

NTunnel forwards the Minecraft server from a remote machine to a local port so you can connect locally as if it were running on your own PC.

---
## Example Usage
### Normal Tunnel: Forward a Remote Server to Localhost
The tunnel server runs on the same machine as the web server (127.0.0.1:3000) and connects to it, while the client listens locally on (127.0.0.1:3000) so your browser can connect locally.

On the remote machine:
```
java -jar ntunnel-v1.0-full.jar \
  --mode=server \
  --tunnel=normal \
  --type=tcp+udp \
  --comm=0.0.0.0:10500 \
  --local=10.0.0.5:3000 \
  --key=your_shared_secret
```

On your local PC
```
java -jar ntunnel-v1.0-full.jar \
  --mode=client \
  --tunnel=normal \
  --type=tcp+udp \
  --host=203.0.113.10:9000 \
  --forward=127.0.0.1:3000 \
  --key=your_shared_secret
```

### Reverse Tunnel: Expose a Local Service
Your local service runs on 127.0.0.1:8080 behind NAT. The server (on a public host) listens for control traffic on :10500 and exposes public port :8080 to outside users, while your local client dials out to the server and forwards traffic to 127.0.0.1:8080 on your local machine.

On the public server:
```
java -jar ntunnel-v1.0-full.jar \
  --mode=server \
  --tunnel=reverse \
  --type=tcp \
  --comm=0.0.0.0:10500 \
  --forward=0.0.0.0:8080 \
  --key=your_shared_secret
```

On your local machine behind NAT:
```
java -jar ntunnel-v1.0-full.jar \
  --mode=client \
  --tunnel=reverse \
  --type=tcp \
  --host=203.0.113.10:10500 \
  --local=127.0.0.1:8080 \
  --key=your_shared_secret
```

## Flag Reference

| Flag      | Meaning                                                                                                                      |
|-----------|------------------------------------------------------------------------------------------------------------------------------|
| --type    | `tcp`, `udp`, or `tcp+udp`                                                                                                   |
| --mode    | `server` or `client`                                                                                                         |
| --tunnel  | `reverse` (default) or `normal`                                                                                              |
| --key     | Optional shared encryption key (use matching values on both sides)                                                           |
| --comm    | Server bind address (`ip:port`) for the tunnel control channel                                                               |
| --host    | Client target (`ip:port`) for the server's `--comm` endpoint                                                                 |
| --forward | In `reverse`: server port exposed to external clients. In normal: local port the client listens on                           |
| --local   | In `reverse`: local service (`ip:port`) the client forwards to. In normal: target service (`ip:port`) the server connects to |

## Building from source
```
git clone https://github.com/I-love-marsh-mellos/ntunnel.git
cd ntunnel

./gradlew fatJar
```
