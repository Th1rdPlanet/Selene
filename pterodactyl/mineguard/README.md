# MineGuard HAProxy runtime

The official HAProxy image's default command reads `/usr/local/etc/haproxy/haproxy.cfg` and does not execute Pterodactyl's `STARTUP` environment variable. Build the Pterodactyl-compatible image on the Wings node:

```sh
docker build --pull=false \
  -t localhost/mineguard-haproxy:3.2.7-pterodactyl \
  -f Dockerfile .
```

Select **MineGuard HAProxy 3.2.7 (Pterodactyl STARTUP)** for the server and keep its startup command as `haproxy -W -db -f /home/container/haproxy.cfg`. Recreate the server container after changing images; restarting a container created from the stock image retains its original entrypoint and command.

The config checks the TCP peer against `mineguard-ingress-ips.txt` in `tcp-request connection` before accepting Proxy Protocol metadata. Refresh that file from MineGuard's current filter-IP feed during deployment. Test the config and runtime without publishing a listener with:

```sh
bash test-haproxy-config.sh
bash test-pterodactyl-runtime.sh
```
