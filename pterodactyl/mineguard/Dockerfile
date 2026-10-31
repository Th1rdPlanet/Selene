FROM haproxy:3.2.7-alpine@sha256:3b80483d47e1c7d1fc7eb4b9104f33d9a51259769be299eb675524dca2bc8157

WORKDIR /home/container
COPY pterodactyl-entrypoint.sh /usr/local/bin/pterodactyl-entrypoint
USER root
RUN chmod 0755 /usr/local/bin/pterodactyl-entrypoint
USER haproxy

ENTRYPOINT ["/usr/local/bin/pterodactyl-entrypoint"]
