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
            Method get = findGet(tel);
            if (get == null) throw new Exception("no get method. Has: " + list(tel));

            long user = read(tel, get, sub, REASON_USER);
            if ("set5g".equals(what) || "set4g".equals(what)) {
                long want = "set5g".equals(what) ? (user | NR) : (user & ~NR);
                if (want != user) {
                    Method set = find(tel, "setAllowedNetworkTypesForReason");
                    if (set == null) set = find(tel, "setAllowedNetworkTypes");
                    if (set == null) throw new Exception("no set method. Has: " + list(tel));
                    Object ok = set.invoke(tel, fill(set, sub, want));
                    if (Boolean.FALSE.equals(ok)) throw new Exception("the phone refused the change");
                }
                user = read(tel, get, sub, REASON_USER);
            }

            // What actually applies: every reason (power, carrier, 2G setting) must allow a type.
            long effective = user;
            for (int r = 1; r <= 3; r++) {
                try { effective &= read(tel, get, sub, r); } catch (Exception ignored) { }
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

    /** The phone service's method with this name, whatever extra parameters this phone adds. */
    private static Method find(Object tel, String name) {
        for (Method m : tel.getClass().getMethods()) {
            if (!m.getName().equals(name)) continue;
            boolean hasLong = false;
            for (Class<?> p : m.getParameterTypes()) if (p == long.class) hasLong = true;
            if (hasLong) return m;
        }
        return null;
    }

    private static Method findGet(Object tel) {
        for (Method m : tel.getClass().getMethods()) {
            if (m.getName().equals("getAllowedNetworkTypesForReason") && m.getReturnType() == long.class) return m;
        }
        return null;
    }

    private static long read(Object tel, Method get, int sub, int reason) throws Exception {
        Class<?>[] ps = get.getParameterTypes();
        Object[] a = new Object[ps.length];
        int ints = 0;
        for (int i = 0; i < ps.length; i++) {
            if (ps[i] == int.class) a[i] = ints++ == 0 ? sub : reason;
            else if (ps[i] == String.class) a[i] = "com.android.shell";
            else if (ps[i] == boolean.class) a[i] = false;
            else throw new Exception("unexpected parameter in " + get);
        }
        return (Long) get.invoke(tel, a);
    }

    /** ints get the SIM id then the reason, the long gets the mask, a String the caller's package. */
    private static Object[] fill(Method m, int sub, long mask) throws Exception {
        Class<?>[] ps = m.getParameterTypes();
        Object[] a = new Object[ps.length];
        int ints = 0;
        for (int i = 0; i < ps.length; i++) {
            if (ps[i] == int.class) a[i] = ints++ == 0 ? sub : REASON_USER;
            else if (ps[i] == long.class) a[i] = mask;
            else if (ps[i] == String.class) a[i] = "com.android.shell";
            else if (ps[i] == boolean.class) a[i] = false;
            else throw new Exception("unexpected parameter in " + m);
        }
        return a;
    }

    /** Network-type methods this phone has, to report back if none fits. */
    private static String list(Object tel) {
        StringBuilder sb = new StringBuilder();
        for (Method m : tel.getClass().getMethods()) {
            if (!m.getName().contains("NetworkType")) continue;
            sb.append(m.getName()).append('(');
            for (Class<?> p : m.getParameterTypes()) sb.append(p.getSimpleName()).append(',');
            sb.append(") ");
        }
        return sb.toString().trim();
    }

    private static String describe(Throwable t) {
        String m = t.getMessage();
        String s = t.getClass().getSimpleName() + (m == null ? "" : ": " + m);
        return s.replace('\n', ' ');
    }
}
