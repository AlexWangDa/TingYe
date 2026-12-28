package cn.tingye.wakeup;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

final class TestViews {
    private TestViews() { }

    private static void visit(View v, List<View> target) {
        target.add(v);
        if (v instanceof ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) visit(g.getChildAt(i), target);
        }
    }

    private static List<View> all(Activity a) {
        List<View> vs = new ArrayList<>();
        visit(a.getWindow().getDecorView(), vs);
        return vs;
    }

    static View find(Activity a, String label) {
        for (View v : all(a)) {
            if (v instanceof TextView t && label.contentEquals(t.getText())) return v;
            if (v.getContentDescription() != null
                    && v.getContentDescription().toString().startsWith(label)) return v;
        }
        fail("Missing " + label + " on " + a);
        return null;
    }

    static void tap(Activity a, String key) {
        View v = find(a, key);
        while (!v.isClickable() && v.getParent() instanceof View parent) v = parent;
        assertTrue(v.isEnabled());
        if (v instanceof CompoundButton b) {
            boolean before = b.isChecked();
            v.performClick();
            assertNotEquals(key, before, b.isChecked());
        } else assertTrue(key, v.performClick());
    }
}
