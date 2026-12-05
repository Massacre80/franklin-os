/*
 * Jio JHSD200 "franklin" status LED input feedback (AOSP 17).
 *
 * LED ownership:
 *  - init (init.amlogic.target.rc) sets the awake/asleep state from debug.tracing.screen_state, which
 *    DisplayPowerController publishes on every display state change (1 = off, 2 = on): awake = sys_led
 *    (green) on, remote_led off; asleep = sys_led off, remote_led on (reads red).
 *  - this daemon only pulses remote_led for PULSE_MS on remote/keyboard/mouse input while the screen
 *    is on (IR and Bluetooth remotes are both plain input devices).
 *
 * Event driven: epoll over /dev/input/event* + inotify on /dev/input (hotplug) + a timerfd that ends
 * the pulse. No polling, no system binder use from vendor code.
 */
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/epoll.h>
#include <sys/inotify.h>
#include <sys/system_properties.h>
#include <sys/timerfd.h>
#include <unistd.h>

#define INPUT_DIR "/dev/input"
#define REMOTE_LED "/sys/class/leds/remote_led/brightness"
#define SCREEN_STATE_PROP "debug.tracing.screen_state"
#define SCREEN_ON "2" /* android.view.Display.STATE_ON */
#define PULSE_MS 300
#define MAX_DEVS 32

static int led_fd = -1;
static int timer_fd = -1;
static int lit;

static struct {
    int fd;
    char name[32];
} devs[MAX_DEVS];

static int screen_on(void) {
    char v[PROP_VALUE_MAX] = "";
    __system_property_get(SCREEN_STATE_PROP, v);
    /* unset until the first display state change: boot always comes up with the screen on */
    return v[0] == '\0' || strcmp(v, SCREEN_ON) == 0;
}

static void led_set(int on) {
    if (led_fd < 0) led_fd = open(REMOTE_LED, O_WRONLY | O_CLOEXEC);
    if (led_fd < 0) return;
    const char* s = on ? "255" : "0";
    if (pwrite(led_fd, s, strlen(s), 0) < 0) {
        close(led_fd);
        led_fd = -1;
    }
}

static void pulse(void) {
    if (!screen_on()) return; /* asleep: init owns the LEDs (remote_led solid) */
    if (!lit) {
        led_set(1);
        lit = 1;
    }
    struct itimerspec ts = {.it_value = {.tv_sec = 0, .tv_nsec = PULSE_MS * 1000000L}};
    timerfd_settime(timer_fd, 0, &ts, NULL); /* (re)arm: continuous input keeps it lit */
}

static void add_dev(int ep, const char* name) {
    if (strncmp(name, "event", 5) != 0) return;
    for (int i = 0; i < MAX_DEVS; i++)
        if (devs[i].fd >= 0 && strcmp(devs[i].name, name) == 0) return;
    for (int i = 0; i < MAX_DEVS; i++) {
        if (devs[i].fd >= 0) continue;
        char path[64];
        snprintf(path, sizeof(path), INPUT_DIR "/%s", name);
        int fd = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
        if (fd < 0) return;
        struct epoll_event ev = {.events = EPOLLIN, .data.u32 = (uint32_t)i};
        if (epoll_ctl(ep, EPOLL_CTL_ADD, fd, &ev) < 0) {
            close(fd);
            return;
        }
        devs[i].fd = fd;
        snprintf(devs[i].name, sizeof(devs[i].name), "%s", name);
        return;
    }
}

static void del_dev(int ep, int i) {
    epoll_ctl(ep, EPOLL_CTL_DEL, devs[i].fd, NULL);
    close(devs[i].fd);
    devs[i].fd = -1;
    devs[i].name[0] = '\0';
}

#define TAG_INOTIFY 1000u
#define TAG_TIMER 1001u

int main(void) {
    for (int i = 0; i < MAX_DEVS; i++) devs[i].fd = -1;

    int ep = epoll_create1(EPOLL_CLOEXEC);
    timer_fd = timerfd_create(CLOCK_MONOTONIC, TFD_NONBLOCK | TFD_CLOEXEC);
    int in_fd = inotify_init1(IN_NONBLOCK | IN_CLOEXEC);
    if (ep < 0 || timer_fd < 0 || in_fd < 0) return 1;
    if (inotify_add_watch(in_fd, INPUT_DIR, IN_CREATE | IN_DELETE | IN_ATTRIB) < 0) return 1;

    struct epoll_event ev = {.events = EPOLLIN, .data.u32 = TAG_INOTIFY};
    epoll_ctl(ep, EPOLL_CTL_ADD, in_fd, &ev);
    ev.data.u32 = TAG_TIMER;
    epoll_ctl(ep, EPOLL_CTL_ADD, timer_fd, &ev);

    DIR* d = opendir(INPUT_DIR);
    if (d) {
        struct dirent* de;
        while ((de = readdir(d)) != NULL) add_dev(ep, de->d_name);
        closedir(d);
    }

    for (;;) {
        struct epoll_event evs[16];
        int n = epoll_wait(ep, evs, 16, -1);
        if (n < 0) {
            if (errno == EINTR) continue;
            return 1;
        }
        for (int k = 0; k < n; k++) {
            uint32_t tag = evs[k].data.u32;
            if (tag == TAG_TIMER) {
                uint64_t exp;
                if (read(timer_fd, &exp, sizeof(exp)) > 0 && lit) {
                    /* end of pulse; leave the LED alone if init switched to the asleep state */
                    if (screen_on()) led_set(0);
                    lit = 0;
                }
            } else if (tag == TAG_INOTIFY) {
                char buf[4096] __attribute__((aligned(__alignof__(struct inotify_event))));
                ssize_t len;
                while ((len = read(in_fd, buf, sizeof(buf))) > 0) {
                    for (char* p = buf; p < buf + len;) {
                        struct inotify_event* ie = (struct inotify_event*)p;
                        /* IN_ATTRIB: node created before ueventd fixed its permissions */
                        if (ie->len && (ie->mask & (IN_CREATE | IN_ATTRIB))) add_dev(ep, ie->name);
                        p += sizeof(*ie) + ie->len;
                    }
                }
            } else if (tag < MAX_DEVS && devs[tag].fd >= 0) {
                struct input_event ie[32];
                ssize_t len = read(devs[tag].fd, ie, sizeof(ie));
                if (len < 0 && errno != EAGAIN) {
                    del_dev(ep, (int)tag); /* device removed (ENODEV) */
                    continue;
                }
                for (ssize_t j = 0; j < len / (ssize_t)sizeof(ie[0]); j++) {
                    if ((ie[j].type == EV_KEY && ie[j].value != 0) || ie[j].type == EV_REL ||
                        ie[j].type == EV_ABS) {
                        pulse();
                        break;
                    }
                }
            }
        }
    }
}
