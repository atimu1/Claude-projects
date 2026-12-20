package com.fivegswitch.app;

import android.os.IBinder;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Runs as the shell user (started through Shizuku with app_process), so it may change the
 * phone's allowed network types, which a normal app can't.
 *
 * Usage: Root get|set5g|set4g SUB_ID
 * Prints one line: "OK user=MASK effective=MASK" or "ERR message".
 */
public final class Root {
    /** TelephonyManager.NETWORK_TYPE_BITMASK_NR: 1 << (NETWORK_TYPE_NR 20 - 1). */
    private static final long NR = 1L << 19;
    /** TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER: the reason Settings uses. */
    private static final int REASON_USER = 0;

    private Root() {}

    public static void main(String[] args) {
        try {
            String what = args[0];
            int sub = Integer.parseInt(args[1]);

            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "phone");
            if (b == null) throw new Exception("phone service not found");
            Object tel = Class.forName("com.android.internal.telephony.ITelephony$Stub")
                    .getMethod("asInterface", IBinder.class).invoke(null, b);
            Method get = tel.getClass().getMethod("getAllowedNetworkTypesForReason", int.class, int.class);

            long user = (Long) get.invoke(tel, sub, REASON_USER);
            if ("set5g".equals(what) || "set4g".equals(what)) {
                long want = "set5g".equals(what) ? (user | NR) : (user & ~NR);
                if (want != user) {
                    Method set = tel.getClass().getMethod("setAllowedNetworkTypesForReason",
                            int.class, int.class, long.class);
                    Object ok = set.invoke(tel, sub, REASON_USER, want);
                    if (Boolean.FALSE.equals(ok)) throw new Exception("the phone refused the change");
                }
                user = (Long) get.invoke(tel, sub, REASON_USER);
            }

            // What actually applies: every reason (power, carrier, 2G setting) must allow a type.
            long effective = user;
            for (int r = 1; r <= 3; r++) {
                try { effective &= (Long) get.invoke(tel, sub, r); } catch (Exception ignored) { }
            }
            System.out.println("OK user=" + user + " effective=" + effective);
        } catch (InvocationTargetException e) {
            Throwable t = e.getCause() != null ? e.getCause() : e;
            System.out.println("ERR " + describe(t));
        } catch (Throwable t) {
            System.out.println("ERR " + describe(t));
        }
        System.out.flush();
        System.exit(0);
    }

    private static String describe(Throwable t) {
        String m = t.getMessage();
        String s = t.getClass().getSimpleName() + (m == null ? "" : ": " + m);
        return s.replace('\n', ' ');
    }
}
