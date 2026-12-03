package bj.formation;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Petits composants utilisés par les écrans de connexion et d'inscription. */
final class AuthUi {

    private AuthUi() {}

    static ScrollView page(Activity activity) {
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.FOND);
        return scroll;
    }

    static LinearLayout column(Context context, int paddingDp) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(Ui.dp(context, paddingDp), Ui.dp(context, 24),
                Ui.dp(context, paddingDp), Ui.dp(context, 28));
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        return column;
    }

    static TextView heading(Context context, String text, int size) {
        TextView view = Ui.text(context, text, size, Ui.TEXTE, true);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    static TextView label(Context context, String text) {
        TextView view = Ui.text(context, text, 13, Ui.TEXTE, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(context, 10), 0, Ui.dp(context, 5));
        view.setLayoutParams(lp);
        return view;
    }

    static EditText input(Context context, String hint, int type) {
        EditText edit = new EditText(context);
        edit.setSingleLine(true);
        edit.setTextSize(15);
        edit.setTextColor(Ui.TEXTE);
        edit.setHintTextColor(Ui.GRIS);
        edit.setHint(hint);
        edit.setInputType(type);
        edit.setPadding(Ui.dp(context, 15), 0, Ui.dp(context, 15), 0);
        edit.setBackground(Ui.forme(context, Color.WHITE, Ui.BORDURE, 14));
        edit.setMinHeight(Ui.dp(context, 52));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(context, 52));
        edit.setLayoutParams(lp);
        return edit;
    }

    static TextView link(Context context, String text, View.OnClickListener listener) {
        TextView view = Ui.text(context, text, 14, Ui.VERT_FONCE, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, Ui.dp(context, 12), 0, Ui.dp(context, 8));
        view.setOnClickListener(listener);
        return view;
    }

    static LinearLayout card(Context context) {
        LinearLayout card = Ui.card(context, Color.WHITE);
        int padding = Ui.dp(context, 20);
        card.setPadding(padding, padding, padding, padding);
        return card;
    }

    static TextView note(Context context, String text) {
        TextView view = Ui.text(context, text, 12, Ui.GRIS, false);
        view.setGravity(Gravity.CENTER);
        view.setLineSpacing(0, 1.2f);
        return view;
    }
}
