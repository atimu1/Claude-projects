/* A finger on the virtual phone's touchscreen, at real speed: hold, drag, fling, taps, edge gesture. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <fcntl.h>
#include <unistd.h>
#include <time.h>
#include <linux/input.h>
static int fd, id = 1, maxX, maxY;
static long long t0;
static long long now(void) { struct timespec t; clock_gettime(CLOCK_REALTIME, &t); return t.tv_sec * 1000LL + t.tv_nsec / 1000000; }
static void ev(int t, int c, int v) { struct input_event e; memset(&e, 0, sizeof e); e.type = t; e.code = c; e.value = v; write(fd, &e, sizeof e); }
static void at(float x, float y) { ev(3, 53, x * maxX); ev(3, 54, y * maxY); ev(0, 0, 0); }
static void down(float x, float y) { ev(3, 47, 0); ev(3, 57, ++id); ev(3, 58, 50); at(x, y); }
static void up(void) { ev(3, 47, 0); ev(3, 57, -1); ev(0, 0, 0); }
static void line(float x0, float y0, float x1, float y1, int ms) { int n = ms / 8; for (int i = 1; i <= n; i++) { usleep(8000); at(x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n); } }
static void say(const char *s) { printf("%6lld ms  %s\n", now() - t0, s); fflush(stdout); }
static void tap(float x, float y) { down(x, y); usleep(60000); up(); }
int main(int c, char **a) {
    t0 = atoll(a[1]);
    int gesture = atoi(a[2]);
    char p[64], n[128];
    for (int i = 0; i < 40; i++) {
        snprintf(p, 64, "/dev/input/event%d", i);
        if ((fd = open(p, O_RDWR)) < 0) continue;
        memset(n, 0, 128); ioctl(fd, EVIOCGNAME(127), n);
        struct input_absinfo x, y;
        if (strstr(n, "multi_touch_1") && !strstr(n, "multi_touch_10") && !strstr(n, "multi_touch_11") && ioctl(fd, EVIOCGABS(53), &x) == 0 && ioctl(fd, EVIOCGABS(54), &y) == 0) { maxX = x.maximum; maxY = y.maximum; break; }
        close(fd); fd = -1;
    }
    if (fd < 0) { puts("no touchscreen"); return 1; }
    say("hold"); down(.012f, .62f); usleep(3500000);
    say("drag"); line(.012f, .62f, .45f, .55f, 500); usleep(2000000);
    say("fling"); line(.45f, .55f, .93f, .47f, 110); up();
    say("flung"); usleep(3000000);
    say("tap middle"); tap(.5f, .5f); usleep(900000);
    say("tap left"); tap(.33f, .33f); usleep(600000);
    say("tap right edge"); tap(.99f, .5f); usleep(1500000);
    if (gesture) { say("edge gesture"); down(.004f, .5f); line(.004f, .5f, .45f, .5f, 140); up(); say("gesture done"); }
    usleep(7000000); say("end");
    return 0;
}
