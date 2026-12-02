package com.example.ufin_lso;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.Toast;
import android.view.WindowManager;
import android.widget.ScrollView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.ArrayList;
import java.util.List;

public class FamilyIncomeFragment extends Fragment {

    // DeletionReasonID written when a member is deactivated from this screen:
    //  22 = row deleted completely (same as MemberFragment 'Other'), 23 = row greyed out (can be restored)
    private static final int REASON_DELETED = 22, REASON_GREYED = 23;

    public static final String ARG_MEMBER_ID = "MemberID";
    public static final String ARG_TOTAL_INCOME = "FamilyTotalIncome";

    private View rootView;
    private MainActivity mainActivity;

    private LinearLayout llMembers;
    private Button btSave;
    private Button btClose;
    private Button btPrevious;
    private Button btNext;
    private Button btEditRows;     // shows / hides the check boxes in the serial number column
    private Button btRemoveRows;   // new rows: deleted; existing rows: greyed out
    private Button btRestoreRows;  // brings greyed-out (removed) existing rows back
    private boolean editMode = false;
    private long currentMemberId = 0;
    private ScrollView scrollView;
    private volatile boolean saving = false;
    private final ExecutorService saveExecutor = Executors.newSingleThreadExecutor();
    private int oldSoftInputMode = -1;
    private EditText etTotalMonthly;      // A) auto-calculated
    private EditText etAnnualFarm;        // B1) farm income (rupees, per the selected frequency; default Yearly)
    private EditText etEffectiveMonthly;  // B1) farm income as monthly amount, auto-calculated
    private EditText etRent;              // B2) house rent: amount typed by the user
    private EditText etOtherIncome;       // B3) pension etc.: amount typed by the user
    private EditText etRentMonthly;       // B2) monthly amount (calculated)
    private EditText etOtherMonthly;      // B3) monthly amount (calculated)
    private Spinner spFreqFarm, spFreqRent, spFreqOther;   // frequency dropdowns of B1 (farm), B2 (house rent), B3 (pension etc.)
    private EditText etFamilyTotal;       // grand total, auto-calculated
    private EditText etPerCapita;         // family total / number of members, auto-calculated

    // true when this screen is shown inside MainActivity's PIF screens (R.layout.newpersonal_info).
    // Then MainActivity's own |< < CLOSE SAVE > >| bar is used; this fragment hides its own buttons
    // and keeps MainActivity's Member / PersonalImpactInfo / FamilyImpactInfo up to date.
    // When opened from Revisit this is false and everything works as before.
    private boolean embedded = false;
    private boolean ready = false;    // initial fill finished (do not push the prefilled values to the model)
    private boolean pushed = false;   // user changed something at least once

    /** One member row as loaded from the DB (used to build the table). */
    private static class MemberRow {
        String name;
        String relation;
        String source;
        long relationId;
        long businessId;
        int monthlyIncome;
        boolean removed;                 // deactivated with Remove on this screen earlier: shown greyed out
        clsMemberData member;            // member from DB
        clsPersonalImpactInfo info;      // income record from DB (can be null)
    }

    // Dropdown lists. Index 0 = blank ("select"), same as CreditCheckFragment.
    private final ArrayList<Integer> relationIds = new ArrayList<>();
    private final ArrayList<String> relationNames = new ArrayList<>();
    private final ArrayList<Integer> businessIds = new ArrayList<>();
    private final ArrayList<String> businessNames = new ArrayList<>();

    private final ArrayList<MemberRow> rows = new ArrayList<>();
    private int totalMonthly = 0;   // sum of MonthlyIncome of all active members

    public FamilyIncomeFragment() {
        // Required empty public constructor
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {

        rootView = inflater.inflate(R.layout.fragment_family_income, container, false);
        mainActivity = (MainActivity) getActivity();

        if (mainActivity == null) {
            return rootView;
        }

        // Inside MainActivity's PIF screens the activity content view is newpersonal_info
        embedded = (mainActivity.CurrentContentView == R.layout.newpersonal_info);

        llMembers = rootView.findViewById(R.id.llMembers);
        etTotalMonthly = rootView.findViewById(R.id.editTextTotalMonthly);
        etAnnualFarm = rootView.findViewById(R.id.editTextAnnualFarm);
        etEffectiveMonthly = rootView.findViewById(R.id.editTextEffectiveMonthly);
        etRent = rootView.findViewById(R.id.editTextRent);
        etOtherIncome = rootView.findViewById(R.id.editTextOtherIncome);
        etFamilyTotal = rootView.findViewById(R.id.editTextFamilyTotal);
        etPerCapita = rootView.findViewById(R.id.editTextPerCapitaIncome);
        etRentMonthly = rootView.findViewById(R.id.editTextRentMonthly);
        etOtherMonthly = rootView.findViewById(R.id.editTextOtherMonthly);
        spFreqFarm = rootView.findViewById(R.id.spinnerFreqFarm);
        spFreqRent = rootView.findViewById(R.id.spinnerFreqRent);
        spFreqOther = rootView.findViewById(R.id.spinnerFreqOther);
        setupFreqSpinner(spFreqFarm, FREQ_ANNUAL);
        setupFreqSpinner(spFreqRent, FREQ_MONTHLY);
        setupFreqSpinner(spFreqOther, FREQ_MONTHLY);

        // 1) Load the data
        long memberId = 0;
        if (getArguments() != null) {
            memberId = getArguments().getLong(ARG_MEMBER_ID, 0);
        }
        if (memberId == 0) {
            memberId = mainActivity.selectedMemberID;   // fallback
        }
        currentMemberId = memberId;
        loadFamilyData(memberId);

        // 2) Show the member rows
        showMemberCards();

        // 3) Initial B and D values (from the main member), C stays empty
        fillEditableDefaults();

        // 4) Recalculate totals whenever a number changes
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { calculate(); }
        };
        etAnnualFarm.addTextChangedListener(watcher);
        etRent.addTextChangedListener(watcher);
        etOtherIncome.addTextChangedListener(watcher);

        calculate();
        setupButtons();
        baseline = signature();
        updateSaveEnabled();
        for (EditText e : new EditText[]{etAnnualFarm, etRent, etOtherIncome}) {
            e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    if (hasFocus) scrollFieldAboveKeyboard(v);
                }
            });
        }

        TextView tv = rootView.findViewById(R.id.textViewRequestFocus);
        if (tv != null) {
            tv.requestFocus();
        }
        ready = true;
        return rootView;
    }

    // Loading data (same approach as ArchivedListFragment / GetMemberInfo)
    private void loadFamilyData(long memberId) {

        rows.clear();
        totalMonthly = 0;

        // Dropdown lists for relation and income source
        loadMaster(ufinDbContract.RelationMaster.TABLE_NAME,
                ufinDbContract.RelationMaster.COLUMN_NAME_RelationID,
                ufinDbContract.RelationMaster.COLUMN_NAME_MarathiDescription,
                ufinDbContract.RelationMaster.COLUMN_NAME_IsActive,
                ufinDbContract.RelationMaster.COLUMN_NAME_SequenceID,
                relationIds, relationNames);
        loadMaster(ufinDbContract.BusinessMaster.TABLE_NAME,
                ufinDbContract.BusinessMaster.COLUMN_NAME_BusinessID,
                ufinDbContract.BusinessMaster.COLUMN_NAME_MarathiDescription,
                ufinDbContract.BusinessMaster.COLUMN_NAME_IsActive,
                ufinDbContract.BusinessMaster.COLUMN_NAME_SequenceID,
                businessIds, businessNames);

        if (!embedded) {
            // Revisit flow: load everything from the DB
            if (memberId == 0) {
                return;
            }

            mainActivity.SQLite_getMembers(memberId, "MemberID");
            if (mainActivity.Member.size() == 0) {
                return;
            }

            // remaining family members
            mainActivity.SQLite_getMembers(mainActivity.Member.get(0).MemberID, "MainMemberID");

            // PersonalImpactInfo of every member
            // (the list is cleared for the first member, the others are appended)
            for (int i = 0; i < mainActivity.Member.size(); i++) {
                mainActivity.SQLite_getPersonalImpactInfo(mainActivity.Member.get(i).MemberID);
            }
            // B2) house rent is stored in MemberFamilyDetails.HouseRentIncome
            try {
                mainActivity.SQLite_getMemberFamilyDetails(mainActivity.Member.get(0).MemberID);
            } catch (Exception ignored) { }
        }
        // PIF screen: use MainActivity's in-memory lists as they are (they may contain unsaved edits
        // and new members that are not in the database yet). Do not reload from the database.
        if (mainActivity.Member == null || mainActivity.Member.size() == 0) {
            return;
        }

        // Build the member rows (same as IncomeFragment: only IsActive == 1)
        for (int i = 0; i < mainActivity.Member.size(); i++) {

            clsMemberData member = mainActivity.Member.get(i);
            // Active members, plus members removed earlier with this screen's Remove button
            // (IsActive = 0, DeletionReasonID = 23): they are shown greyed out and can be restored.
            boolean removedEarlier = (member.IsActive == 0 && member.DeletionReasonID == REASON_GREYED);
            if (member.IsActive != 1 && !removedEarlier) {
                continue;
            }

            clsPersonalImpactInfo info = findImpactInfo(member.MemberID);

            MemberRow row = new MemberRow();
            row.name = buildName(member);
            row.member = member;
            row.info = info;
            row.removed = removedEarlier;
            row.relation = lookupMarathi(
                    ufinDbContract.RelationMaster.TABLE_NAME,
                    ufinDbContract.RelationMaster.COLUMN_NAME_RelationID,
                    ufinDbContract.RelationMaster.COLUMN_NAME_MarathiDescription,
                    member.RelationID);

            row.relationId = member.RelationID;
            ensureInList(relationIds, relationNames, member.RelationID, row.relation);

            if (info != null) {
                row.businessId = info.BusinessID;
                row.source = lookupMarathi(
                        ufinDbContract.BusinessMaster.TABLE_NAME,
                        ufinDbContract.BusinessMaster.COLUMN_NAME_BusinessID,
                        ufinDbContract.BusinessMaster.COLUMN_NAME_MarathiDescription,
                        info.BusinessID);
                row.monthlyIncome = info.MonthlyIncome;
                ensureInList(businessIds, businessNames, info.BusinessID, row.source);
            } else {
                row.source = "";
                row.businessId = 0;
                row.monthlyIncome = 0;
            }

            if (!row.removed) totalMonthly += row.monthlyIncome;
            rows.add(row);
        }
    }

    private clsPersonalImpactInfo findImpactInfo(long memberId) {
        for (int j = 0; j < mainActivity.PersonalImpactInfo.size(); j++) {
            if (mainActivity.PersonalImpactInfo.get(j).MemberID == memberId) {
                return mainActivity.PersonalImpactInfo.get(j);
            }
        }
        return null;
    }

    private String buildName(clsMemberData m) {
        StringBuilder sb = new StringBuilder();
        String[] parts = {m.Fname, m.Mname, m.Lname};
        for (String p : parts) {
            if (p == null) continue;
            p = p.trim();
            if (p.isEmpty() || p.equalsIgnoreCase("NA")) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
        }
        return sb.toString();
    }

    /** Reads IsActive=1 rows from M_RELATION / M_PROFESSION ordered by SequenceID. Index 0 = blank. */
    private void loadMaster(String table, String idCol, String textCol, String activeCol,
                            String seqCol, ArrayList<Integer> ids, ArrayList<String> names) {

        ids.clear();
        names.clear();
        ids.add(0);
        names.add("");

        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            ufinDbHelper helper = new ufinDbHelper(mainActivity.getBaseContext());
            db = helper.getReadableDatabase();
            c = db.query(table,
                    new String[]{idCol, textCol},
                    activeCol + "=?",
                    new String[]{"1"},
                    null, null,
                    seqCol + " ASC");

            if (c != null && c.moveToFirst()) {
                do {
                    ids.add(Integer.valueOf(c.getString(0)));
                    String s = c.getString(1);
                    names.add(s == null ? "?" : s);
                } while (c.moveToNext());
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            if (c != null) c.close();
            if (db != null) db.close();
        }
    }

    private void ensureInList(ArrayList<Integer> ids, ArrayList<String> names, long id, String text) {
        if (id == 0 || ids.contains((int) id)) {
            return;
        }
        ids.add((int) id);
        names.add((text == null || text.isEmpty()) ? "?" : text);
    }

    /** Reads the Marathi description from M_RELATION / M_PROFESSION. */
    private String lookupMarathi(String table, String idColumn, String textColumn, long id) {

        if (id == 0) {
            return "";
        }

        SQLiteDatabase db = null;
        Cursor c = null;
        try {
            ufinDbHelper helper = new ufinDbHelper(mainActivity.getBaseContext());
            db = helper.getReadableDatabase();
            c = db.query(table,
                    new String[]{textColumn},
                    idColumn + "=?",
                    new String[]{String.valueOf(id)},
                    null, null, null);

            if (c != null && c.moveToFirst()) {
                String s = c.getString(0);
                return (s == null) ? "" : s;
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            if (c != null) c.close();
            if (db != null) db.close();
        }
        return "";
    }

    // Filling the screen
    // Font size of the table cells (7 columns have to fit on the screen)
    private static final int TEXT_SP = 16;
    private static final int NUM_SP = 15;   // number cells (narrow columns)

    // Table column weights: serial | name | relation | source | frequency | rupees | monthly income
    // (the same numbers are used in fragment_family_income.xml for rows B1, B2, B3 so the columns line up)
    private static final float[] COL_WEIGHT = {22f, 66f, 72f, 82f, 68f, 54f, 54f};

    // Frequency dropdown (Daily / Weekly / Monthly / Yearly)
    private static final String[] FREQ = {"Daily", "Weekly", "Monthly", "Yearly"};
    private static final int FREQ_MONTHLY = 2, FREQ_ANNUAL = 3;
    // Weeks counted in one month for the "Weekly" option (change here if the business rule differs)
    private static final double WEEKS_PER_MONTH = 4;

    /** Multiplier that converts the entered amount into a monthly amount. */
    private static double factor(int freqPos) {
        switch (freqPos) {
            case 0: return 30;               // Daily
            case 1: return WEEKS_PER_MONTH;  // Weekly
            case 3: return 1 / 12.0;         // Yearly
            default: return 1;               // Monthly
        }
    }

    private int monthlyOf(Spinner sp, EditText amt) {
        return (int) Math.round(toInt(amt) * factor(sp.getSelectedItemPosition()));
    }

    // ------------------------------------------------------------------
    // Remember the frequency (and typed amount) of B1, B2, B3.
    // The DB stores only the converted amount, so the frequency is kept in SharedPreferences
    // (keyed by the main member's ID) and is used on reopen only if it still converts to the DB value.
    // ------------------------------------------------------------------
    private android.content.SharedPreferences freqPrefs() {
        return requireContext().getSharedPreferences("family_income_freq",
                android.content.Context.MODE_PRIVATE);
    }

    private long mainMemberKey() {
        return (mainActivity.Member != null && mainActivity.Member.size() > 0)
                ? mainActivity.Member.get(0).MemberID : 0;
    }

    /** Remembers the frequency + typed amount of B1, B2, B3. Call on the UI thread. */
    private void saveFreqPrefs() {
        if (!isAdded()) return;
        long id = mainMemberKey();
        if (id == 0) return;
        freqPrefs().edit()
                .putInt(id + "_farm_f", spFreqFarm.getSelectedItemPosition())
                .putInt(id + "_farm_a", toInt(etAnnualFarm))
                .putInt(id + "_rent_f", spFreqRent.getSelectedItemPosition())
                .putInt(id + "_rent_a", toInt(etRent))
                .putInt(id + "_other_f", spFreqOther.getSelectedItemPosition())
                .putInt(id + "_other_a", toInt(etOtherIncome))
                .apply();
    }

    /**
     * Restores the saved frequency/amount only if it still converts to the value in the DB
     * (dbValue is yearly for farm, monthly for rent/other). Otherwise the default is shown.
     */
    private void applySavedFreq(EditText et, Spinner sp, String key, int dbValue,
                                int defaultFreq, boolean yearlyInDb) {
        long id = mainMemberKey();
        int freq = defaultFreq;
        String amount = dbValue > 0 ? String.valueOf(dbValue) : "";
        if (id != 0 && dbValue > 0) {
            android.content.SharedPreferences p = freqPrefs();
            int f = p.getInt(id + "_" + key + "_f", -1);
            int a = p.getInt(id + "_" + key + "_a", -1);
            if (f >= 0 && f < FREQ.length && a > 0) {
                int converted = (int) Math.round(a * factor(f) * (yearlyInDb ? 12 : 1));
                if (converted == dbValue) {
                    freq = f;
                    amount = String.valueOf(a);
                }
            }
        }
        et.setText(amount);
        sp.setSelection(freq);
    }

    /** One editable table row. */
    private static class RowHolder {
        LinearLayout line;
        FrameLayout serialBox;   // serial number cell: holds the serial number and the check box
        TextView tvSerial;
        CheckBox cbSelect;       // visible only in edit mode
        EditText etName;
        Spinner spRelation;
        Spinner spSource;
        Spinner spFreq;          // Daily / Weekly / Monthly / Yearly
        EditText etIncome;       // rupees typed by the user (per frequency)
        TextView tvMonthly;      // monthly income (calculated)
        boolean original;                // loaded from the DB when the screen opened (Remove only greys it out)
        boolean removed;                 // existing member greyed out by Remove (not counted in totals)
        clsMemberData member;            // null = new (not yet saved) row
        clsPersonalImpactInfo info;
    }

    private final ArrayList<RowHolder> holders = new ArrayList<>();
    // Rows of members that exist in the DB and were deleted from the table; they are deactivated on Save
    private final ArrayList<RowHolder> removedHolders = new ArrayList<>();
    private boolean rebalancePending = false;

    private final TextWatcher rowWatcher = new TextWatcher() {
        @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
        @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
        @Override public void afterTextChanged(Editable s) {
            calculate();          // A) and the total update immediately
            scheduleRebalance();  // add / delete rows
        }
    };

    private void showMemberCards() {

        llMembers.removeAllViews();
        holders.clear();

        // Header row (index 0)
        llMembers.addView(makeHeaderRow(
                new String[]{"अनु क्र.", "कुटुंबातील सदस्यांची नावे", "नाते",
                        "सभासदाच्या उत्पन्नाचे साधन - नोकरी/व्यवसाय",
                        "उत्पन्न\n(Daily, Weekly, Monthly, Yearly)", "रूपये", "मासिक उत्पन्न"}));

        // Members from the DB
        for (int i = 0; i < rows.size(); i++) {
            MemberRow r = rows.get(i);
            RowHolder h = addRow(r.name, r.relationId, r.businessId, String.valueOf(r.monthlyIncome));
            h.member = r.member;
            h.info = r.info;
            h.original = true;
            h.etName.setEnabled(false);   // name and relation of existing members cannot be edited
            applyRowState(h);
            if (r.removed) setRowRemoved(h, true);
        }

        // Always keep one blank row at the end and fix the serial numbers
        rebalance();
    }

    // ------------------------------------------------------------------
    // Rules for adding / deleting rows
    // ------------------------------------------------------------------

    /** All four fields of the row are empty. */
    private boolean isRowEmpty(RowHolder h) {
        return text(h.etName).isEmpty()
                && h.spRelation.getSelectedItemPosition() == 0
                && h.spSource.getSelectedItemPosition() == 0
                && text(h.etIncome).isEmpty();
    }

    /** All four fields of the row are filled. (Relax the rule here if needed.) */
    private boolean isRowComplete(RowHolder h) {
        return !text(h.etName).isEmpty()
                && h.spRelation.getSelectedItemPosition() > 0
                && h.spSource.getSelectedItemPosition() > 0
                && !text(h.etIncome).isEmpty();
    }

    // Edit / Remove (check boxes in the serial number column)

    /** Edit button: shows the check boxes; pressed again it hides them. */
    private void setEditMode(boolean on) {
        editMode = on;
        refreshSelectUi();
    }

    /** Check boxes are shown only in edit mode, on filled rows, and never on the main member's row. */
    private void refreshSelectUi() {
        RowHolder main = firstSavedHolder();
        for (RowHolder h : holders) {
            boolean show = editMode && !isRowEmpty(h) && h != main;
            h.cbSelect.setVisibility(show ? View.VISIBLE : View.GONE);
            h.tvSerial.setVisibility(show ? View.INVISIBLE : View.VISIBLE);
            if (!show) h.cbSelect.setChecked(false);
        }
        updateRemoveEnabled();
    }

    private void updateRemoveEnabled() {
        if (btRemoveRows == null || btRestoreRows == null) return;
        boolean anyActive = false, anyRemoved = false;
        for (RowHolder h : holders) {
            if (h.cbSelect.getVisibility() == View.VISIBLE && h.cbSelect.isChecked()) {
                if (h.removed) anyRemoved = true; else anyActive = true;
            }
        }
        btRemoveRows.setEnabled(editMode && anyActive && !saving);
        btRestoreRows.setEnabled(editMode && anyRemoved && !saving);   // only when a greyed row is checked
    }

    /**
     * Remove button: a row that was added now (not in the DB yet) is deleted completely;
     * a row of an existing member is greyed out, excluded from the totals and deactivated on Save.
     */
    private void removeCheckedRows() {
        if (saving) return;
        for (int i = holders.size() - 1; i >= 0; i--) {
            RowHolder h = holders.get(i);
            if (h.removed || h.cbSelect.getVisibility() != View.VISIBLE || !h.cbSelect.isChecked()) continue;
            if (h.original) {
                setRowRemoved(h, true);          // member that was there when the screen opened: grey out
            } else {
                // Row added on this screen (even if it was already saved): delete it completely;
                // if it is in the DB it is deactivated on the next Save
                llMembers.removeView(h.line);
                holders.remove(i);
                if (h.member != null && !removedHolders.contains(h)) removedHolders.add(h);
            }
        }
        editMode = false;   // leave edit mode; rebalance() re-numbers, keeps one blank row and updates Save
        rebalance();
    }

    /** Restore button: brings the checked greyed-out rows back. */
    private void restoreCheckedRows() {
        if (saving) return;
        for (RowHolder h : holders) {
            if (h.removed && h.cbSelect.getVisibility() == View.VISIBLE && h.cbSelect.isChecked()) {
                setRowRemoved(h, false);
            }
        }
        editMode = false;
        rebalance();
    }

    /** Greys out (removed) or re-enables (restored) a row of an existing member. */
    private void setRowRemoved(RowHolder h, boolean removed) {
        h.removed = removed;
        h.line.setBackgroundColor(removed ? 0xFFBDBDBD : Color.TRANSPARENT);
        for (int i = 0; i < h.line.getChildCount(); i++) {
            View c = h.line.getChildAt(i);
            if (c == h.serialBox) continue;      // the check box stays fully visible
            c.setAlpha(removed ? 0.45f : 1f);
        }
        h.etName.setEnabled(!removed && !h.original);   // name of a member already in the DB is fixed
        h.etIncome.setEnabled(!removed);
        applyRowState(h);
    }

    /** A new (unsaved) row: its dropdowns appear and are enabled only after a name has been typed. */
    private void applyRowState(RowHolder h) {
        boolean on = (h.member != null) || !text(h.etName).isEmpty();
        int vis = on ? View.VISIBLE : View.INVISIBLE;
        h.spRelation.setVisibility(vis);
        h.spSource.setVisibility(vis);
        h.spFreq.setVisibility(vis);
        boolean enabled = on && !h.removed;
        h.spRelation.setEnabled(enabled && !h.original);   // relation of a member already in the DB is fixed
        h.spSource.setEnabled(enabled);
        h.spFreq.setEnabled(enabled);
    }

    private String text(EditText e) {
        return e.getText().toString().trim();
    }

    private void scheduleRebalance() {
        if (rebalancePending) return;
        rebalancePending = true;
        llMembers.post(new Runnable() {
            @Override
            public void run() {
                rebalancePending = false;
                if (isAdded()) {
                    rebalance();
                }
            }
        });
    }

    private void rebalance() {

        // 1) Remove completely empty rows except the last one
        //    (the main member's row is never removed: the main member cannot be deactivated)
        RowHolder mainHolder = firstSavedHolder();
        for (int i = holders.size() - 2; i >= 0; i--) {
            RowHolder h = holders.get(i);
            if (isRowEmpty(h) && h != mainHolder) {
                llMembers.removeView(h.line);
                holders.remove(i);
                // A member that is already in the DB must also be deactivated in the DB on Save
                if (h.member != null && !removedHolders.contains(h)) removedHolders.add(h);
            }
        }

        // 2) Last row: if it is filled add a new blank row below; if there are no rows add the first one
        if (holders.isEmpty()) {
            addRow("", 0, 0, "");
        } else {
            RowHolder last = holders.get(holders.size() - 1);
            if (isRowComplete(last)) {
                addRow("", 0, 0, "");
            }
        }

        for (RowHolder h : holders) applyRowState(h);

        // 3) Renumber the serial numbers
        // A blank row has no serial number; it gets one as soon as something is filled in
        int serial = 1;
        for (int i = 0; i < holders.size(); i++) {
            RowHolder h = holders.get(i);
            if (isRowEmpty(h)) {
                h.tvSerial.setText("");
            } else {
                h.tvSerial.setText(toMarathiDigits(serial++));
            }
        }

        refreshSelectUi();
        calculate();
    }

    // Building the table rows
    private LinearLayout makeHeaderRow(String[] titles) {

        LinearLayout line = newRowLayout();

        for (int c = 0; c < titles.length; c++) {
            TextView tv = new TextView(requireContext());
            styleCell(tv, c);
            tv.setGravity(Gravity.CENTER);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);   // table headings
            tv.setText(titles[c]);
            line.addView(tv);
        }
        return line;
    }

    private RowHolder addRow(String name, long relationId, long businessId, String income) {

        RowHolder h = new RowHolder();
        h.line = newRowLayout();

        // Serial number cell: the number, and a check box that replaces it in edit mode
        h.serialBox = new FrameLayout(requireContext());
        h.serialBox.setBackgroundResource(R.drawable.customborder);
        h.serialBox.setMinimumHeight(dp(44));
        h.serialBox.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, COL_WEIGHT[0]));

        h.tvSerial = new TextView(requireContext());
        h.tvSerial.setGravity(Gravity.CENTER);
        h.tvSerial.setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP);
        h.tvSerial.setTextColor(Color.BLACK);
        h.serialBox.addView(h.tvSerial, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final CheckBox cb = new CheckBox(requireContext());
        cb.setPadding(0, 0, 0, 0);
        cb.setMinWidth(0);
        cb.setMinimumWidth(0);
        cb.setScaleX(0.7f);          // the serial column is narrow
        cb.setScaleY(0.7f);
        cb.setClickable(false);      // the whole cell is the touch target (see below)
        cb.setFocusable(false);
        cb.setVisibility(View.GONE);
        h.cbSelect = cb;
        h.serialBox.addView(cb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        h.serialBox.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (cb.getVisibility() == View.VISIBLE) {
                    cb.toggle();
                    updateRemoveEnabled();
                }
            }
        });
        h.line.addView(h.serialBox);

        h.etName = makeEditCell(1, name, false);
        h.spRelation = makeSpinnerCell(2, relationNames, relationIds, relationId);
        h.spSource = makeSpinnerCell(3, businessNames, businessIds, businessId);
        h.spFreq = makeFreqCell(4);
        h.etIncome = makeEditCell(5, income, true);
        h.tvMonthly = new TextView(requireContext());
        styleCell(h.tvMonthly, 6);
        h.tvMonthly.setGravity(Gravity.CENTER);
        h.tvMonthly.setTypeface(null, Typeface.BOLD);
        h.tvMonthly.setTextSize(TypedValue.COMPLEX_UNIT_SP, NUM_SP);
        h.tvMonthly.setText(income);

        h.line.addView(h.etName);
        h.line.addView(boxed(h.spRelation, 2));
        h.line.addView(boxed(h.spSource, 3));
        h.line.addView(boxed(h.spFreq, 4));
        h.line.addView(h.etIncome);
        h.line.addView(h.tvMonthly);

        llMembers.addView(h.line);   // after the header, at the end
        holders.add(h);
        applyRowState(h);
        return h;
    }

    /** Bordered table cell that holds a Spinner; the Spinner keeps its default style, so the dropdown arrow is visible. */
    private View boxed(Spinner sp, int col) {
        FrameLayout box = new FrameLayout(requireContext());
        box.setBackgroundResource(R.drawable.customborder);
        box.setMinimumHeight(dp(44));
        box.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, COL_WEIGHT[col]));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        lp.setMargins(dp(6), dp(4), 0, dp(4));   // keep the text away from the left border
        box.addView(sp, lp);
        return box;
    }

    /** Frequency dropdown for a table row (default Monthly). */
    private Spinner makeFreqCell(int col) {
        Spinner sp = new Spinner(requireContext());
        sp.setAdapter(new FreqAdapter());
        sp.setSelection(FREQ_MONTHLY, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                calculate();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
        return sp;
    }

    /** Frequency dropdown of the B1, B2, B3 rows (defined in the XML). */
    private void setupFreqSpinner(Spinner sp, int selection) {
        sp.setAdapter(new FreqAdapter());
        sp.setSelection(selection, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                calculate();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
    }

    /** Adapter of the frequency dropdown: black, bold, centred text. */
    private class FreqAdapter extends ArrayAdapter<String> {

        FreqAdapter() {
            super(requireContext(), android.R.layout.simple_spinner_item, FREQ);
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        }

        private View style(View v, int sp) {
            TextView tv = (TextView) v;
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
            tv.setTextColor(Color.BLACK);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(false);
            tv.setPadding(0, 0, 0, 0);
            return tv;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            return style(super.getView(position, convertView, parent), 15);
        }

        @Override
        public View getDropDownView(int position, View convertView, ViewGroup parent) {
            View v = style(super.getDropDownView(position, convertView, parent), 20);
            v.setPadding(dp(12), dp(12), dp(12), dp(12));
            return v;
        }
    }

    /** Dropdown cell for relation / income source. */
    private Spinner makeSpinnerCell(int col, List<String> names, List<Integer> ids, long selectedId) {

        Spinner sp = new Spinner(requireContext());
        sp.setAdapter(new CellAdapter(names));

        int pos = ids.indexOf((int) selectedId);
        sp.setSelection(pos < 0 ? 0 : pos, false);

        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                calculate();
                scheduleRebalance();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
        return sp;
    }

    /** Dropdown adapter: black text in the closed cell; larger, easy-to-tap items when opened. */
    private class CellAdapter extends ArrayAdapter<String> {

        CellAdapter(List<String> items) {
            super(requireContext(), android.R.layout.simple_spinner_item, items);
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView tv = (TextView) super.getView(position, convertView, parent);
            tv.setText(getItem(position));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP);
            tv.setTextColor(Color.BLACK);
            tv.setSingleLine(false);
            tv.setMaxLines(8);      // long names are shown fully; the row gets taller
            tv.setEllipsize(null);
            tv.setPadding(0, 0, 0, 0);
            return tv;
        }

        @Override
        public View getDropDownView(int position, View convertView, ViewGroup parent) {
            TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
            tv.setText(position == 0 ? "— निवडा —" : getItem(position));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            tv.setTextColor(position == 0 ? Color.GRAY : Color.BLACK);
            tv.setSingleLine(false);
            tv.setEllipsize(null);
            tv.setPadding(dp(12), dp(12), dp(12), dp(12));
            return tv;
        }
    }

    private EditText makeEditCell(int col, String value, boolean number) {

        EditText et = new EditText(requireContext());
        styleCell(et, col);
        et.setText(value);   // text is set before the watcher is attached, so nothing is triggered

        if (number) {
            et.setInputType(InputType.TYPE_CLASS_NUMBER);
            et.setMaxLines(1);
            et.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
            et.setGravity(Gravity.CENTER);
            et.setTextSize(TypedValue.COMPLEX_UNIT_SP, NUM_SP);
        } else {
            et.setRawInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            et.setHorizontallyScrolling(false);
            et.setMaxLines(3);
            et.setImeOptions(EditorInfo.IME_ACTION_NEXT);
            et.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        }

        et.addTextChangedListener(rowWatcher);
        et.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(final View v, boolean hasFocus) {
                if (hasFocus) scrollFieldAboveKeyboard(v);
            }
        });
        return et;
    }

    /** Scrolls so that the field stays visible above the keyboard (~400dp). */
    private void scrollFieldAboveKeyboard(final View v) {
        if (scrollView == null) return;
        scrollView.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isAdded()) return;
                int[] loc = new int[2];
                v.getLocationOnScreen(loc);
                int[] sloc = new int[2];
                scrollView.getLocationOnScreen(sloc);
                int fieldTop = loc[1] - sloc[1] + scrollView.getScrollY();
                scrollView.smoothScrollTo(0, Math.max(0, fieldTop - dp(120)));
            }
        }, 250);
    }

    private LinearLayout newRowLayout() {
        LinearLayout line = new LinearLayout(requireContext());
        // Cells have different baselines (TextView / EditText / Spinner); with baseline alignment
        // they shift vertically after a re-layout and gaps appear between rows.
        line.setBaselineAligned(false);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return line;
    }

    /** Same look for every cell: border, black text, common font size. */
    private void styleCell(TextView tv, int col) {
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, COL_WEIGHT[col]));
        tv.setBackgroundResource(R.drawable.customborder);
        tv.setPadding(dp(4), dp(8), dp(4), dp(8));
        tv.setMinHeight(dp(44));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP);
        tv.setTextColor(Color.BLACK);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) applyNoResizeMode();
    }

    @Override
    public void onPause() {
        super.onPause();
        restoreSoftInputMode();
    }

    /** Called when the next screen opens (hidden) and when we come back (shown). */
    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            restoreSoftInputMode();
        } else {
            applyNoResizeMode();
        }
    }

    /** Keeps the footer buttons fixed when the keyboard opens; the keyboard simply covers them. */
    private void applyNoResizeMode() {
        if (getActivity() == null) return;
        if (oldSoftInputMode == -1) {
            oldSoftInputMode = getActivity().getWindow().getAttributes().softInputMode;
        }
        getActivity().getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
    }

    private void restoreSoftInputMode() {
        if (getActivity() != null && oldSoftInputMode != -1) {
            getActivity().getWindow().setSoftInputMode(oldSoftInputMode);
            oldSoftInputMode = -1;
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        saveExecutor.shutdown();
    }

    // ------------------------------------------------------------------
    // Close / Save
    // ------------------------------------------------------------------
    private void setupButtons() {
        btClose = rootView.findViewById(R.id.buttonCloseFamilyIncome);
        btSave = rootView.findViewById(R.id.buttonSaveFamilyIncome);
        btPrevious = rootView.findViewById(R.id.buttonPrevious);
        btNext = rootView.findViewById(R.id.buttonNext);
        scrollView = rootView.findViewById(R.id.scrollFamilyIncome);
        btEditRows = rootView.findViewById(R.id.buttonEditRows);
        btRemoveRows = rootView.findViewById(R.id.buttonRemoveRows);
        btRemoveRows.setEnabled(false);
        btRestoreRows = rootView.findViewById(R.id.buttonRestoreRows);
        btRestoreRows.setEnabled(false);
        btRestoreRows.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                restoreCheckedRows();
            }
        });
        btEditRows.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (saving) return;
                setEditMode(!editMode);   // click = show check boxes, click again = hide them
            }
        });
        btRemoveRows.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                removeCheckedRows();
            }
        });

        if (embedded) {
            hideOwnButtons();
            return;   // MainActivity's bar does Close / Save / Next
        }

        // First screen: nothing before it, Next is available
        btPrevious.setEnabled(false);
        btNext.setEnabled(true);

        btClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (saving) return;      // no Close while saving
                closeScreen();
            }
        });

        btSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startSave();
            }
        });

        btNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (saving) return;
                openNextScreen();
            }
        });
    }

    /** Hides this fragment's own < CLOSE SAVE > buttons (PIF screen uses MainActivity's bar). */
    private void hideOwnButtons() {
        Button[] bs = {btPrevious, btClose, btSave, btNext};
        for (Button b : bs) {
            if (b != null) b.setVisibility(View.GONE);
        }
        View p = btClose != null ? (View) btClose.getParent() : null;
        if (p instanceof ViewGroup && p != rootView) {
            ViewGroup g = (ViewGroup) p;
            boolean allGone = true;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (g.getChildAt(i).getVisibility() != View.GONE) {
                    allGone = false;
                    break;
                }
            }
            if (allGone) g.setVisibility(View.GONE);
        }
    }

    /**
     * PIF screen: writes the table into MainActivity's objects (Member, PersonalImpactInfo,
     * FamilyImpactInfo.FamilyTotalIncome) so MainActivity's SAVE saves them.
     * Starts only after the user changed something, so just opening the screen does not modify the data.
     */
    private void pushToModel() {
        if (!embedded || !ready || baseline == null) return;
        if (!pushed && signature().equals(baseline)) return;
        pushed = true;

        try {
            final String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH)
                    .format(java.util.Calendar.getInstance().getTime());
            long t = Math.max(mainActivity.LastTimeInMillis, System.currentTimeMillis());
            final clsMemberData mainMember =
                    (mainActivity.Member.size() > 0) ? mainActivity.Member.get(0) : null;
            final RowHolder first = firstSavedHolder();

            // B1 = yearly amount, B2 + B3 = one monthly amount (same as startSave)
            final int yearly = (int) Math.round(toInt(etAnnualFarm)
                    * factor(spFreqFarm.getSelectedItemPosition()) * 12);
            final int other = monthlyOf(spFreqOther, etOtherIncome);   // B3) pension etc. only (house rent is saved separately)
            final int rent = monthlyOf(spFreqRent, etRent);

            for (RowHolder h : holders) {
                if (isRowEmpty(h)) continue;

                int relPos = h.spRelation.getSelectedItemPosition();
                int busPos = h.spSource.getSelectedItemPosition();
                long relationId = (relPos > 0) ? relationIds.get(relPos) : 0;
                long businessId = (busPos > 0) ? businessIds.get(busPos) : 0;
                int income = monthlyOf(h.spFreq, h.etIncome);
                String name = text(h.etName).replaceAll("\\s+", " ");

                // ---------- New row: create the member in memory (not in the DB yet) ----------
                if (h.member == null) {
                    if (!isRowComplete(h) || mainMember == null) continue;   // wait until all 4 fields are filled

                    clsMemberData m = new clsMemberData();
                    m.InitNewMember(mainActivity.strToday);
                    m.BranchID = mainMember.BranchID;
                    m.GroupID = mainMember.GroupID;
                    m.MainMemberID = mainMember.MemberID;
                    m.AddressID = mainMember.AddressID;
                    m.RelationID = relationId;
                    m.EncodedBy = mainActivity.UserID;
                    m.JoiningDate = mainActivity.strToday;
                    applyName(m, name);
                    t += 1000;
                    if (m.MemberID == 0) m.MemberID = t;   // MemberID is built from the time (see note)

                    clsPersonalImpactInfo ni = new clsPersonalImpactInfo();
                    ni.Init_PersonalImpactInfo();
                    ni.EncodedBy = mainActivity.UserID;
                    ni.MemberID = m.MemberID;
                    ni.MonthlyIncome = income;
                    ni.BusinessID = businessId;

                    // keep Member / tMember / PersonalImpactInfo / tPersonalImpactInfo indexes in sync.
                    // The t* lists get blank objects so MainActivity sees this member as "changed / new".
                    mainActivity.Member.add(m);
                    clsMemberData tm = new clsMemberData();
                    tm.InitNewMember(mainActivity.strToday);
                    mainActivity.tMember.add(tm);

                    mainActivity.PersonalImpactInfo.add(ni);
                    clsPersonalImpactInfo ti = new clsPersonalImpactInfo();
                    ti.Init_PersonalImpactInfo();
                    mainActivity.tPersonalImpactInfo.add(ti);

                    h.member = m;
                    h.info = ni;
                    continue;
                }

                // ---------- Existing member: update the in-memory objects ----------
                clsMemberData m = h.member;
                if (!h.original) {   // name / relation of members loaded earlier are fixed
                    if (!name.isEmpty() && !name.equals(buildName(m))) applyName(m, name);
                    if (relationId > 0) m.RelationID = relationId;
                }

                if (h.removed) {
                    if (m.IsActive == 1) {
                        m.IsActive = 0;
                        m.DeactivateDate = today;
                        m.DeletionReasonID = REASON_GREYED;
                    }
                } else if (m.IsActive == 0) {
                    m.IsActive = 1;           // restored
                    m.DeactivateDate = "NA";
                    m.DeletionReasonID = 0;
                }

                clsPersonalImpactInfo info = (h.info != null) ? h.info : findImpactInfo(m.MemberID);
                if (info == null) {
                    info = new clsPersonalImpactInfo();
                    info.Init_PersonalImpactInfo();
                    info.EncodedBy = mainActivity.UserID;
                    info.MemberID = m.MemberID;
                    mainActivity.PersonalImpactInfo.add(info);
                    clsPersonalImpactInfo ti = new clsPersonalImpactInfo();
                    ti.Init_PersonalImpactInfo();
                    mainActivity.tPersonalImpactInfo.add(ti);
                }
                h.info = info;

                info.IsActive = h.removed ? 0 : 1;
                info.MonthlyIncome = income;
                info.BusinessID = businessId;
                if (h == first) {
                    info.YearlyIncome = yearly;
                    info.OtherMonthlyIncome = other;
                }
            }

            // ---------- Rows deleted completely from the table ----------
            for (RowHolder d : removedHolders) {
                if (d.member != null && d.member.IsActive == 1) {
                    d.member.IsActive = 0;
                    d.member.DeactivateDate = today;
                    d.member.DeletionReasonID = REASON_DELETED;
                    if (d.info != null) d.info.IsActive = 0;
                }
            }

            // Remember the frequency of B1, B2, B3 (the DB keeps only the converted amounts)
            saveFreqPrefs();

            mainActivity.LastTimeInMillis = t;

            // B2) house rent -> MemberFamilyDetails.HouseRentIncome (saved by MainActivity's SAVE)
            if (mainActivity.MemberFamilyDetails != null) mainActivity.MemberFamilyDetails.HouseRentIncome = rent;

            // The expense screen reads this when it is opened without arguments
            mainActivity.FamilyImpactInfo.FamilyTotalIncome = toInt(etFamilyTotal);
        } catch (Exception ignored) { }
    }

    /** > : opens the next screen (monthly expense). This screen is only hidden, so the entered data is still there when we come back. */
    private void openNextScreen() {
        if (!isAdded()) return;

        // close the keyboard if it is open
        View focus = rootView.findFocus();
        if (focus != null) {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager)
                            requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            focus.clearFocus();
        }

        FamilyExpenseFragment next = new FamilyExpenseFragment();
        Bundle args = new Bundle();
        args.putLong(FamilyIncomeFragment.ARG_MEMBER_ID, currentMemberId);
        long totalIncome = 0;
        try {
            String t = etFamilyTotal.getText().toString().replaceAll("[^0-9]", "");
            if (!t.isEmpty()) totalIncome = Long.parseLong(t);
        } catch (Exception ignored) { }
        args.putLong(ARG_TOTAL_INCOME, totalIncome);
        next.setArguments(args);

        requireActivity().getSupportFragmentManager()
                .beginTransaction()
                .hide(this)
                .add(R.id.fragment_container, next)
                .addToBackStack(null)
                .commit();
    }

    private void closeScreen() {
        if (isAdded()) {
            requireActivity().getSupportFragmentManager().popBackStack();
        }
    }

    /** Splits the name into "First Middle Last". A single word goes only into Fname. */
    private void applyName(clsMemberData m, String full) {
        String[] p = full.trim().split("\\s+");
        if (p.length == 1) {
            m.Fname = p[0];
            m.Mname = "";
            m.Lname = "";
        } else if (p.length == 2) {
            m.Fname = p[0];
            m.Mname = "";
            m.Lname = p[1];
        } else {
            m.Fname = p[0];
            m.Lname = p[p.length - 1];
            StringBuilder mid = new StringBuilder();
            for (int k = 1; k < p.length - 1; k++) {
                if (mid.length() > 0) mid.append(' ');
                mid.append(p[k]);
            }
            m.Mname = mid.toString();
        }
    }

    /** UI thread: collects the values first, then the DB work runs in the background. */
    private void startSave() {

        if (saving) return;          // ignore double clicks / repeated taps
        saving = true;
        saveFreqPrefs();             // remember the frequency of B1, B2, B3 (UI thread)
        btSave.setEnabled(false);
        btClose.setEnabled(false);
        btNext.setEnabled(false);
        btEditRows.setEnabled(false);
        btRemoveRows.setEnabled(false);
        btRestoreRows.setEnabled(false);
        btSave.setText("...");

        // close the keyboard and clear focus from any field
        View focus = rootView.findFocus();
        if (focus != null) {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager)
                            requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            focus.clearFocus();
        }

        // Read the UI values now (never touch Views from the background thread)
        final ArrayList<SaveItem> items = new ArrayList<>();
        RowHolder first = firstSavedHolder();
        for (RowHolder h : holders) {
            if (isRowEmpty(h) || h.removed) continue;   // greyed-out rows are not updated
            SaveItem it = new SaveItem();
            it.holder = h;
            it.member = h.member;
            it.info = h.info;
            it.isNewRow = (h.member == null);
            it.serial = h.tvSerial.getText().toString();
            it.name = text(h.etName).replaceAll("\\s+", " ");   // remove double spaces
            int relPos = h.spRelation.getSelectedItemPosition();
            int busPos = h.spSource.getSelectedItemPosition();
            it.relationId = (relPos > 0) ? relationIds.get(relPos) : 0;
            it.businessId = (busPos > 0) ? businessIds.get(busPos) : 0;
            it.income = monthlyOf(h.spFreq, h.etIncome);   // monthly amount
            it.complete = isRowComplete(h);
            it.isMainMember = (h == first);
            items.add(it);
        }
        // B1) is stored as a yearly amount, B2 + B3 as one monthly amount
        final ArrayList<RowHolder> toDeactivate = new ArrayList<>(removedHolders);
        final ArrayList<RowHolder> toReactivate = new ArrayList<>();
        for (RowHolder h : holders) {
            if (h.member == null) continue;
            if (h.removed && h.member.IsActive == 1 && !toDeactivate.contains(h)) toDeactivate.add(h);   // greyed out
            if (!h.removed && h.member.IsActive == 0) toReactivate.add(h);   // restored after it was saved as removed
        }
        // B1) farm income is stored as a yearly amount (whatever frequency is selected)
        final int yearly = (int) Math.round(toInt(etAnnualFarm) * factor(spFreqFarm.getSelectedItemPosition()) * 12);
        final int other = monthlyOf(spFreqOther, etOtherIncome);   // B3) pension etc. only (house rent is saved separately)
        final int rent = monthlyOf(spFreqRent, etRent);

        // Main member's info needed for new members (Branch, Group, Address, MainMemberID)
        final clsMemberData mainMember =
                (mainActivity.Member.size() > 0) ? mainActivity.Member.get(0) : null;

        saveExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final String msg = doSave(items, toDeactivate, toReactivate, yearly, other, rent, mainMember);
                final FragmentActivity act = getActivity();
                if (act == null) {
                    saving = false;
                    return;
                }
                act.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        saving = false;
                        if (!isAdded()) return;
                        btClose.setEnabled(true);
                        btNext.setEnabled(true);
                        btEditRows.setEnabled(true);
                        updateRemoveEnabled();
                        btSave.setText("Save");
                        baseline = signature();
                        updateSaveEnabled();

                        for (SaveItem it : items) {
                            if (it.holder == null) continue;

                            // If a new row was created in the DB it is now an "existing" row,
                            // so the next Save updates it instead of creating the member again.
                            if (it.isNewRow && it.createdMember) {
                                it.holder.member = it.member;
                                it.holder.info = it.info;

                                // Also add it to mainActivity's lists for other screens (Member and PersonalImpactInfo indexes must match)
                                mainActivity.Member.add(it.member);
                                clsMemberData tm = new clsMemberData();
                                it.member.Copy_Memberdata(tm);
                                mainActivity.tMember.add(tm);

                                mainActivity.PersonalImpactInfo.add(it.info);
                                clsPersonalImpactInfo ti = new clsPersonalImpactInfo();
                                it.info.Copy_PersonalImpactInfo(ti);
                                mainActivity.tPersonalImpactInfo.add(ti);

                            } else if (it.holder.info == null && it.info != null) {
                                it.holder.info = it.info;
                            }
                        }

                        // Deleted members that were deactivated in the DB are no longer pending
                        for (RowHolder d : toDeactivate) {
                            if (d.member != null && d.member.IsActive == 0) removedHolders.remove(d);
                        }

                        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
                        // do not close the page; it closes only when Close is pressed
                    }
                });
            }
        });
    }

    /** Copy of the UI values for use on the background thread. */
    private static class SaveItem {
        RowHolder holder;
        clsMemberData member;
        clsPersonalImpactInfo info;
        boolean isNewRow;
        boolean complete;           // all four fields filled
        boolean createdMember;      // the new member was created in the DB
        boolean isMainMember;
        String serial;
        String name;
        long relationId;
        long businessId;
        int income;
    }

    /** Background thread: DB work only. Returns the message to show. */
    private String doSave(ArrayList<SaveItem> items, ArrayList<RowHolder> toDeactivate,
                          ArrayList<RowHolder> toReactivate,
                          int yearly, int other, int rent, clsMemberData mainMember) {

        int memberUpdated = 0;
        int incomeUpdated = 0;
        int memberCreated = 0;
        int memberRemoved = 0;
        int memberRestored = 0;
        boolean error = false;
        StringBuilder incomplete = new StringBuilder();

        // App rule: move the time forward by 1 second for every save, because MemberID is built from the time.
        // If the time stayed the same, two new members would get the same MemberID.
        long t = Math.max(mainActivity.LastTimeInMillis, System.currentTimeMillis());

        try {
            // ---------- Members restored after they had been removed: activate them again ----------
            for (RowHolder d : toReactivate) {
                clsMemberData m = d.member;
                m.IsActive = 1;
                m.DeactivateDate = "NA";
                m.DeletionReasonID = 0;
                t += 1000;
                if (!mainActivity.SQLite_saveMember(m, t, true)) {
                    m.IsActive = 0;
                    m.DeactivateDate = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH)
                            .format(java.util.Calendar.getInstance().getTime());
                    m.DeletionReasonID = REASON_GREYED;
                    error = true;
                    continue;
                }
                memberRestored++;
                if (d.info != null) {
                    d.info.IsActive = 1;
                    t += 1000;
                    if (!mainActivity.SQLite_savePersonalImpactInfo(d.info, t, true)) error = true;
                }
            }

            for (SaveItem it : items) {

                // ---------- New row: create a new member in the DB ----------
                if (it.isNewRow) {

                    if (!it.complete) {
                        if (incomplete.length() > 0) incomplete.append(", ");
                        incomplete.append(it.serial);
                        continue;
                    }
                    if (mainMember == null || mainMember.MemberID == 0) {
                        error = true;
                        continue;
                    }

                    // New member, same as MemberFragment.MemberInit()
                    clsMemberData m = new clsMemberData();
                    m.InitNewMember(mainActivity.strToday);
                    m.BranchID = mainMember.BranchID;
                    m.GroupID = mainMember.GroupID;
                    m.MainMemberID = mainMember.MemberID;
                    m.AddressID = mainMember.AddressID;
                    m.RelationID = it.relationId;
                    m.EncodedBy = mainActivity.UserID;
                    m.JoiningDate = mainActivity.strToday;
                    applyName(m, it.name);

                    t += 1000;
                    if (mainActivity.SQLite_saveMember(m, t, true)) {
                        it.member = m;
                        it.createdMember = true;
                        memberCreated++;
                    } else {
                        m.MemberID = 0;     // the next Save will insert it again
                        error = true;
                        continue;
                    }

                    clsPersonalImpactInfo ni = new clsPersonalImpactInfo();
                    ni.Init_PersonalImpactInfo();
                    ni.EncodedBy = mainActivity.UserID;
                    ni.MemberID = m.MemberID;
                    ni.MonthlyIncome = it.income;
                    ni.BusinessID = it.businessId;
                    it.info = ni;

                    t += 1000;
                    if (mainActivity.SQLite_savePersonalImpactInfo(ni, t, true)) {
                        incomeUpdated++;
                    } else {
                        error = true;   // member was created; the income will be saved on the next Save
                    }
                    continue;
                }

                // ---------- Existing member: update if something changed ----------
                long newRelationId = (it.relationId > 0) ? it.relationId : it.member.RelationID;

                boolean memberChanged = false;
                if (!it.name.isEmpty() && !it.name.equals(buildName(it.member))) {
                    applyName(it.member, it.name);
                    memberChanged = true;
                }
                if (newRelationId != it.member.RelationID) {
                    it.member.RelationID = newRelationId;
                    memberChanged = true;
                }
                if (memberChanged) {
                    t += 1000;
                    if (mainActivity.SQLite_saveMember(it.member, t, true)) {
                        memberUpdated++;
                    } else {
                        error = true;
                    }
                }

                clsPersonalImpactInfo info = it.info;
                boolean incomeChanged = false;
                if (info == null) {
                    info = new clsPersonalImpactInfo();
                    info.Init_PersonalImpactInfo();
                    info.EncodedBy = mainActivity.UserID;
                    info.MemberID = it.member.MemberID;
                    it.info = info;
                    incomeChanged = true;
                }
                if (info.MemberDetailsForImpactID == 0) {
                    incomeChanged = true;       // was never written to the DB before
                }
                if (info.MonthlyIncome != it.income) {
                    info.MonthlyIncome = it.income;
                    incomeChanged = true;
                }
                if (info.BusinessID != it.businessId) {
                    info.BusinessID = it.businessId;
                    incomeChanged = true;
                }

                // Main member (first row): B1, B2, B3 are also stored in his income record
                if (it.isMainMember) {
                    if (info.YearlyIncome != yearly) {
                        info.YearlyIncome = yearly;
                        incomeChanged = true;
                    }
                    if (info.OtherMonthlyIncome != other) {
                        info.OtherMonthlyIncome = other;
                        incomeChanged = true;
                    }
                }

                if (incomeChanged) {
                    t += 1000;
                    if (mainActivity.SQLite_savePersonalImpactInfo(info, t, true)) {
                        incomeUpdated++;
                    } else {
                        error = true;
                    }
                }
            }

            // ---------- Members deleted from the table: deactivate them in the DB ----------
            String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH)
                    .format(java.util.Calendar.getInstance().getTime());
            for (RowHolder d : toDeactivate) {
                clsMemberData m = d.member;
                if (m == null || m.IsActive == 0) continue;
                m.IsActive = 0;
                m.DeactivateDate = today;
                m.DeletionReasonID = d.removed ? REASON_GREYED : REASON_DELETED;
                t += 1000;
                if (mainActivity.SQLite_saveMember(m, t, true)) {
                    memberRemoved++;
                } else {
                    m.IsActive = 1;           // not saved; will be tried again on the next Save
                    m.DeactivateDate = "NA";
                    m.DeletionReasonID = 0;
                    error = true;
                    continue;
                }
                if (d.info != null) {
                    d.info.IsActive = 0;
                    t += 1000;
                    if (!mainActivity.SQLite_savePersonalImpactInfo(d.info, t, true)) error = true;
                }
            }

            // ---------- B2) house rent -> MemberFamilyDetails.HouseRentIncome ----------
            if (mainMember != null && mainActivity.MemberFamilyDetails != null
                    && mainActivity.MemberFamilyDetails.MemberFamilyDetailsID > 0
                    && mainActivity.MemberFamilyDetails.MemberID == mainMember.MemberID) {
                if (mainActivity.MemberFamilyDetails.HouseRentIncome != rent) {
                    mainActivity.MemberFamilyDetails.HouseRentIncome = rent;
                    t += 1000;
                    if (mainActivity.SQLite_saveMemberFamilyDetails(t, true)) incomeUpdated++;
                    else error = true;
                }
            } else if (rent > 0) {
                error = true;   // this member has no family details record, the house rent cannot be saved
            }
        } catch (Exception e) {
            e.printStackTrace();
            error = true;
        }

        mainActivity.LastTimeInMillis = t;

        String msg;
        if (error) {
            msg = "सेव्ह करताना अडचण आली.";
        } else if (memberCreated + memberUpdated + incomeUpdated + memberRemoved + memberRestored == 0 && incomplete.length() == 0) {
            msg = "काही बदल नाही.";
        } else {
            msg = "सेव्ह झाले.";
            if (memberCreated > 0) {
                msg += " नवीन सदस्य: " + memberCreated + ".";
            }
            if (memberRemoved > 0) {
                msg += " काढलेले सदस्य: " + memberRemoved + ".";
            }
            if (memberRestored > 0) {
                msg += " पुन्हा चालू केलेले सदस्य: " + memberRestored + ".";
            }
        }
        if (incomplete.length() > 0) {
            msg += " ओळ " + incomplete + " अपूर्ण आहे (नाव, नाते, साधन, उत्पन्न चारही भरा), ती सेव्ह झाली नाही.";
        }
        return msg;
    }

    /** The first DB member row = the main member. */
    private RowHolder firstSavedHolder() {
        for (RowHolder h : holders) {
            if (h.member != null) return h;
        }
        return null;
    }

    private void fillEditableDefaults() {

        // Main member = PersonalImpactInfo.get(0), same as IncomeFragment
        clsPersonalImpactInfo first = null;
        if (mainActivity.PersonalImpactInfo != null
                && mainActivity.PersonalImpactInfo.size() > 0) {
            first = mainActivity.PersonalImpactInfo.get(0);
        }

        int yearlyDb = (first != null) ? first.YearlyIncome : 0;        // B1) DB value is a yearly amount
        int otherDb = (first != null) ? first.OtherMonthlyIncome : 0;   // B3) pension etc. (monthly amount)

        // B2) house rent = MemberFamilyDetails.HouseRentIncome (monthly)
        int rent = 0;
        try {
            if (mainActivity.MemberFamilyDetails != null
                    && (embedded || (mainActivity.Member.size() > 0
                    && mainActivity.MemberFamilyDetails.MemberID == mainActivity.Member.get(0).MemberID)))
                rent = mainActivity.MemberFamilyDetails.HouseRentIncome;
        } catch (Exception ignored) { }

        // The saved frequency (if it still matches the DB value) is shown again; otherwise the default
        applySavedFreq(etAnnualFarm, spFreqFarm, "farm", yearlyDb, FREQ_ANNUAL, true);
        applySavedFreq(etRent, spFreqRent, "rent", rent, FREQ_MONTHLY, false);
        applySavedFreq(etOtherIncome, spFreqOther, "other", otherDb, FREQ_MONTHLY, false);
    }

    /**
     * A     = sum of the monthly income of all members
     * B, C, D = amount x frequency factor (monthly amount)
     * total = A + B + C + D (all monthly)
     */
    private void calculate() {
        if (etFamilyTotal == null || etPerCapita == null || spFreqFarm == null || spFreqRent == null || spFreqOther == null) return;

        // A) = sum of the monthly income of all table rows (updates immediately when edited)
        totalMonthly = 0;
        for (RowHolder h : holders) {
            int m = monthlyOf(h.spFreq, h.etIncome);
            if (!h.removed) totalMonthly += m;   // greyed-out (removed) rows are not counted
            h.tvMonthly.setText(text(h.etIncome).isEmpty() ? "" : String.valueOf(m));
        }

        int effectiveMonthly = monthlyOf(spFreqFarm, etAnnualFarm);   // B1) farm income as a monthly amount
        int rentMonthly = monthlyOf(spFreqRent, etRent);
        int otherMonthly = monthlyOf(spFreqOther, etOtherIncome);
        int familyTotal = totalMonthly + effectiveMonthly + rentMonthly + otherMonthly;

        etTotalMonthly.setText(String.valueOf(totalMonthly));
        etEffectiveMonthly.setText(String.valueOf(effectiveMonthly));
        etRentMonthly.setText(String.valueOf(rentMonthly));
        etOtherMonthly.setText(String.valueOf(otherMonthly));
        etFamilyTotal.setText(String.valueOf(familyTotal));

        // Per capita income = family total / number of members listed in the table (same rule as the old IncomeFragment)
        int members = 0;
        for (RowHolder h : holders) {
            if (!isRowEmpty(h) && !h.removed) members++;
        }
        etPerCapita.setText(String.valueOf(members > 0 ? familyTotal / members : 0));
        pushToModel();
        updateSaveEnabled();
    }

    // Save is enabled only after something has changed
    private String baseline = null;

    private String signature() {
        StringBuilder sb = new StringBuilder();
        for (RowHolder h : holders) {
            if (isRowEmpty(h)) continue;
            sb.append(text(h.etName)).append('|')
                    .append(h.spRelation.getSelectedItemPosition()).append('|')
                    .append(h.spSource.getSelectedItemPosition()).append('|')
                    .append(h.spFreq.getSelectedItemPosition()).append('|')
                    .append(text(h.etIncome)).append(h.removed ? "|R" : "|A").append(';');
        }
        sb.append(text(etAnnualFarm)).append(':').append(spFreqFarm.getSelectedItemPosition()).append('|')
                .append(text(etRent)).append(':').append(spFreqRent.getSelectedItemPosition()).append('|')
                .append(text(etOtherIncome)).append(':').append(spFreqOther.getSelectedItemPosition());
        return sb.toString();
    }

    private void updateSaveEnabled() {
        if (btSave == null || baseline == null || saving) return;
        btSave.setEnabled(!signature().equals(baseline));
    }

    // Small helpers
    private int toInt(EditText e) {
        String s = e.getText().toString().trim();
        if (s.isEmpty()) return 0;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private String toMarathiDigits(int number) {
        String digits = "०१२३४५६७८९";
        StringBuilder sb = new StringBuilder();
        for (char ch : String.valueOf(number).toCharArray()) {
            sb.append(Character.isDigit(ch) ? digits.charAt(ch - '0') : ch);
        }
        return sb.toString();
    }

    public int getFamilyTotal() {
        return toInt(etFamilyTotal);
    }
}