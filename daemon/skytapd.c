
#define _GNU_SOURCE

#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <linux/uhid.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>

#define STX_PORT 45731
#define STX_AUTH_TOKEN "skytap-v1-9f4c2a71d8e64b03"
#define STX_MAX_CLIENTS 8
#define STX_LINE_MAX 192
#define STX_C_PRESS_MS 50

static volatile sig_atomic_t g_stop = 0;

static void on_signal(int sig) {
    (void)sig;
    g_stop = 1;
}

static const uint8_t hid_keyboard_desc[] = {
    0x05, 0x01, 0x09, 0x06, 0xA1, 0x01,
    0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01,
    0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
    0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
    0x95, 0x05, 0x75, 0x01, 0x05, 0x08, 0x19, 0x01, 0x29, 0x05,
    0x91, 0x02,
    0x95, 0x01, 0x75, 0x03, 0x91, 0x01,
    0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07,
    0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
    0xC0
};

struct kb_state {
    int fd;
    int shift_down;
    int c_down;
    long long c_release_at_ms;
};

struct client {
    int fd;
    int authed;
    char buf[STX_LINE_MAX];
    size_t len;
};

static long long now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (long long)ts.tv_sec * 1000LL + ts.tv_nsec / 1000000LL;
}

static int write_event(int fd, struct uhid_event *ev) {
    ssize_t n;
    do {
        n = write(fd, ev, sizeof(*ev));
    } while (n < 0 && errno == EINTR);
    if (n < 0) {
        fprintf(stderr, "skytapd: write /dev/uhid failed: %s\n", strerror(errno));
        return -1;
    }
    return 0;
}

static int send_report(int fd, int shift, int c) {
    struct uhid_event ev;
    uint8_t report[8];
    memset(&ev, 0, sizeof(ev));
    memset(report, 0, sizeof(report));
    if (shift) report[0] |= 0x02;
    if (c) report[2] = 0x06;
    ev.type = UHID_INPUT2;
    ev.u.input2.size = sizeof(report);
    memcpy(ev.u.input2.data, report, sizeof(report));
    return write_event(fd, &ev);
}

static void kb_update(struct kb_state *kb) {
    send_report(kb->fd, kb->shift_down, kb->c_down);
}

static void kb_release_all(struct kb_state *kb) {
    if (!kb->shift_down && !kb->c_down) return;
    kb->shift_down = 0;
    kb->c_down = 0;
    kb->c_release_at_ms = 0;
    kb_update(kb);
}

static int send_str(int fd, const char *s) {
    size_t left = strlen(s);
    while (left > 0) {
        ssize_t n = send(fd, s, left, MSG_NOSIGNAL);
        if (n < 0) {
            if (errno == EINTR) continue;
            return -1;
        }
        s += n;
        left -= (size_t)n;
    }
    return 0;
}

static void close_client(struct client *clients, int i, int *owner, struct kb_state *kb) {
    if (clients[i].fd < 0) return;
    if (*owner == i) {
        *owner = -1;

        kb_release_all(kb);
    }
    close(clients[i].fd);
    clients[i].fd = -1;
    clients[i].authed = 0;
    clients[i].len = 0;
}

static int handle_line(struct client *clients, int ci, int *owner, struct kb_state *kb, char *line) {
    struct client *cl = &clients[ci];
    size_t n = strlen(line);
    while (n > 0 && (line[n - 1] == '\r' || line[n - 1] == '\n')) line[--n] = '\0';
    if (n == 0) return 0;

    if (!cl->authed) {
        if (strncmp(line, "AUTH ", 5) == 0 && strcmp(line + 5, STX_AUTH_TOKEN) == 0) {
            cl->authed = 1;
            return send_str(cl->fd, "OK\n");
        }
        send_str(cl->fd, "ERR\n");
        return -1;
    }

    if (strcmp(line, "PING") == 0) {
        return send_str(cl->fd, "PONG\n");
    }
    if (strcmp(line, "SD") == 0) {
        if (*owner == -1 || *owner == ci) {
            *owner = ci;
            if (!kb->shift_down) {
                kb->shift_down = 1;
                kb_update(kb);
            }
        }
        return 0;
    }
    if (strcmp(line, "SU") == 0) {
        if (*owner == ci && kb->shift_down) {
            kb->shift_down = 0;
            kb_update(kb);

            if (!kb->c_down) *owner = -1;
        }
        return 0;
    }
    if (strcmp(line, "C") == 0) {
        if (*owner == -1 || *owner == ci) {
            *owner = ci;
            if (!kb->c_down) {
                kb->c_down = 1;
                kb->c_release_at_ms = now_ms() + STX_C_PRESS_MS;
                kb_update(kb);
            }
        }
        return 0;
    }
    return send_str(cl->fd, "ERR\n");
}

static int setup_listener(void) {
    int fd = socket(AF_INET, SOCK_STREAM | SOCK_CLOEXEC, 0);
    int one = 1;
    struct sockaddr_in addr;
    if (fd < 0) return -1;
    setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &one, sizeof(one));
    memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_port = htons(STX_PORT);
    addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    if (bind(fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        fprintf(stderr, "skytapd: bind 127.0.0.1:%d failed: %s\n", STX_PORT, strerror(errno));
        close(fd);
        return -1;
    }
    if (listen(fd, 4) < 0) {
        close(fd);
        return -1;
    }
    fcntl(fd, F_SETFL, fcntl(fd, F_GETFL, 0) | O_NONBLOCK);
    return fd;
}

int main(void) {
    struct sigaction sa;
    struct uhid_event ev;
    struct kb_state kb;
    struct client clients[STX_MAX_CLIENTS];
    int listen_fd = -1;
    int owner = -1;
    int i;

    memset(&sa, 0, sizeof(sa));
    sa.sa_handler = on_signal;
    sigemptyset(&sa.sa_mask);
    sigaction(SIGTERM, &sa, NULL);
    sigaction(SIGINT, &sa, NULL);
    sigaction(SIGHUP, &sa, NULL);
    signal(SIGPIPE, SIG_IGN);

    kb.fd = open("/dev/uhid", O_RDWR | O_CLOEXEC);
    kb.shift_down = 0;
    kb.c_down = 0;
    kb.c_release_at_ms = 0;
    if (kb.fd < 0) {
        fprintf(stderr, "skytapd: open /dev/uhid failed: %s\n", strerror(errno));
        return 1;
    }

    memset(&ev, 0, sizeof(ev));
    ev.type = UHID_CREATE2;
    snprintf((char *)ev.u.create2.name, sizeof(ev.u.create2.name), "SkyTap Keyboard");
    snprintf((char *)ev.u.create2.phys, sizeof(ev.u.create2.phys), "uhid/skytap");
    ev.u.create2.rd_size = sizeof(hid_keyboard_desc);
    memcpy(ev.u.create2.rd_data, hid_keyboard_desc, sizeof(hid_keyboard_desc));
    ev.u.create2.bus = BUS_USB;
    ev.u.create2.vendor = 0x1234;
    ev.u.create2.product = 0x5679;
    ev.u.create2.version = 1;
    ev.u.create2.country = 0;
    if (write_event(kb.fd, &ev) < 0) {
        close(kb.fd);
        return 1;
    }

    for (;;) {
        ssize_t n;
        if (g_stop) {
            close(kb.fd);
            return 0;
        }
        n = read(kb.fd, &ev, sizeof(ev));
        if (n < 0) {
            if (errno == EINTR) continue;
            fprintf(stderr, "skytapd: read /dev/uhid failed: %s\n", strerror(errno));
            close(kb.fd);
            return 1;
        }
        if (ev.type == UHID_START) break;
    }

    {
        struct pollfd pfd;
        pfd.fd = kb.fd;
        pfd.events = POLLIN;
        while (poll(&pfd, 1, 0) > 0) {
            if (read(kb.fd, &ev, sizeof(ev)) <= 0) break;
        }
    }
    send_report(kb.fd, 0, 0);
    usleep(50000);

    listen_fd = setup_listener();
    if (listen_fd < 0) {
        memset(&ev, 0, sizeof(ev));
        ev.type = UHID_DESTROY;
        write_event(kb.fd, &ev);
        close(kb.fd);
        return 1;
    }
    for (i = 0; i < STX_MAX_CLIENTS; i++) {
        clients[i].fd = -1;
        clients[i].authed = 0;
        clients[i].len = 0;
    }
    fprintf(stderr, "skytapd: ready, listening on 127.0.0.1:%d\n", STX_PORT);
    fflush(stderr);

    while (!g_stop) {
        struct pollfd pfds[2 + STX_MAX_CLIENTS];
        int map[2 + STX_MAX_CLIENTS];
        int nfds = 0;
        int timeout = -1;
        int rc;

        if (kb.c_down) {
            long long left = kb.c_release_at_ms - now_ms();
            timeout = left <= 0 ? 0 : (left > 1000 ? 1000 : (int)left);
        }

        pfds[nfds].fd = kb.fd;
        pfds[nfds].events = POLLIN;
        map[nfds] = -1;
        nfds++;
        pfds[nfds].fd = listen_fd;
        pfds[nfds].events = POLLIN;
        map[nfds] = -2;
        nfds++;
        for (i = 0; i < STX_MAX_CLIENTS; i++) {
            if (clients[i].fd >= 0) {
                pfds[nfds].fd = clients[i].fd;
                pfds[nfds].events = POLLIN;
                map[nfds] = i;
                nfds++;
            }
        }

        rc = poll(pfds, (nfds_t)nfds, timeout);
        if (rc < 0) {
            if (errno == EINTR) continue;
            break;
        }

        if (kb.c_down && now_ms() >= kb.c_release_at_ms) {
            kb.c_down = 0;
            kb.c_release_at_ms = 0;
            kb_update(&kb);
            if (!kb.shift_down && owner >= 0) owner = -1;
        }

        if (rc == 0) continue;

        for (i = 0; i < nfds; i++) {
            short re = pfds[i].revents;
            if (!re) continue;
            if (map[i] == -1) {

                ssize_t n = read(kb.fd, &ev, sizeof(ev));
                if (n < 0 && errno != EINTR && errno != EAGAIN) {
                    fprintf(stderr, "skytapd: uhid read error: %s\n", strerror(errno));
                    g_stop = 1;
                }
            } else if (map[i] == -2) {
                for (;;) {
                    int cfd = accept4(listen_fd, NULL, NULL, SOCK_NONBLOCK | SOCK_CLOEXEC);
                    int slot = -1;
                    int one = 1;
                    if (cfd < 0) {
                        if (errno != EAGAIN && errno != EWOULDBLOCK && errno != EINTR)
                            fprintf(stderr, "skytapd: accept failed: %s\n", strerror(errno));
                        break;
                    }
                    setsockopt(cfd, IPPROTO_TCP, TCP_NODELAY, &one, sizeof(one));
                    for (int k = 0; k < STX_MAX_CLIENTS; k++) {
                        if (clients[k].fd < 0) {
                            slot = k;
                            break;
                        }
                    }
                    if (slot < 0) {
                        close(cfd);
                    } else {
                        clients[slot].fd = cfd;
                        clients[slot].authed = 0;
                        clients[slot].len = 0;
                    }
                }
            } else {
                int ci = map[i];
                struct client *cl = &clients[ci];
                char tmp[256];
                ssize_t n;
                if (cl->fd < 0) continue;
                n = recv(cl->fd, tmp, sizeof(tmp), 0);
                if (n <= 0) {
                    if (n < 0 && (errno == EINTR || errno == EAGAIN || errno == EWOULDBLOCK)) continue;
                    close_client(clients, ci, &owner, &kb);
                    continue;
                }
                for (ssize_t k = 0; k < n; k++) {
                    char ch = tmp[k];
                    if (ch == '\n') {
                        cl->buf[cl->len] = '\0';
                        if (handle_line(clients, ci, &owner, &kb, cl->buf) < 0) {
                            close_client(clients, ci, &owner, &kb);
                            break;
                        }
                        cl->len = 0;
                    } else if (cl->len + 1 < sizeof(cl->buf)) {
                        cl->buf[cl->len++] = ch;
                    } else {
                            close_client(clients, ci, &owner, &kb);
                        break;
                    }
                }
                if (re & (POLLHUP | POLLERR)) {
                    close_client(clients, ci, &owner, &kb);
                }
            }
        }
    }

    kb_release_all(&kb);
    for (i = 0; i < STX_MAX_CLIENTS; i++) close_client(clients, i, &owner, &kb);
    if (listen_fd >= 0) close(listen_fd);
    memset(&ev, 0, sizeof(ev));
    ev.type = UHID_DESTROY;
    write_event(kb.fd, &ev);
    close(kb.fd);
    return 0;
}
