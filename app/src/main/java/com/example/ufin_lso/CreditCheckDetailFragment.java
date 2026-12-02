package com.example.ufin_lso;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.ufin_lso.Adapter.CreditCheckLoanAdapter;
import com.example.ufin_lso.Model.CreditCheckLoan;


import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CreditCheckDetailFragment extends Fragment {

    private static final String TAG = "CB_DETAIL";
    private static final String MFI_NAME_SUFFIX = " Annapurna Microfinance";   // added after the MFI name
    private static final String ARG_MEMBER_ID = "memberID";
    private static final String ARG_ORG_ID = "orgID";

    private long memberID = -1;
    private long orgID = -1;

    private RecyclerView rvCreditCheckLoans;
    private Button backbtn;
    private Button previewbtn;
    private Button printbtn;

    private TextView tvCBStatus;
    private TextView tvCBScore;
    private TextView tvActiveLoans;
    private TextView tvTotalLoanBalance;
    private TextView tvLastLoanStatus;
    private TextView tvCheckedDate;
    private TextView tvMemberName;
    private TextView tvSavingAccountNo;
    private TextView tvCurrentbalance;
    private TextView tvSummaryEmiTotal;
    private CreditCheckLoanAdapter adapter;
    HorizontalScrollView hsvLoanHeader;

    private final ArrayList<CreditCheckLoan> loanList = new ArrayList<>();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private boolean isBackPressed = false;

    // summary values of the CB record (used in the PDF)
    private String cbActiveLoans = "0";
    private String cbTotalBalance = "0";
    private String cbStatusText = "";

    public CreditCheckDetailFragment() {}

    public static CreditCheckDetailFragment newInstance(long memberID, long orgID) {
        CreditCheckDetailFragment fragment = new CreditCheckDetailFragment();

        Bundle args = new Bundle();
        args.putLong(ARG_MEMBER_ID, memberID);
        args.putLong(ARG_ORG_ID, orgID);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {

        View view = inflater.inflate(R.layout.fragment_credit_check_detail, container, false);
        Bundle args = getArguments();

        if (args != null) {
            memberID = args.getLong(ARG_MEMBER_ID, -1);
            orgID = args.getLong(ARG_ORG_ID, -1);
        }

        rvCreditCheckLoans = view.findViewById(R.id.rvCreditCheckLoans);
        backbtn = view.findViewById(R.id.backbtn);
        previewbtn = view.findViewById(R.id.previewbtn);
        printbtn = view.findViewById(R.id.printbtn);

//        tvCBStatus = view.findViewById(R.id.tvCBStatus);
        tvCBScore = view.findViewById(R.id.tvSummaryCBScore);
        tvMemberName = view.findViewById(R.id.tvSummaryMemberName);
        tvSavingAccountNo = view.findViewById(R.id.tvSummarySavingAccount);
        tvActiveLoans = view.findViewById(R.id.tvSummaryactiveloan);
        tvCurrentbalance = view.findViewById(R.id.tvSummarycurrentbal);
        tvSummaryEmiTotal = view.findViewById(R.id.tvSummaryEmiTotal);
        hsvLoanHeader = view.findViewById(R.id.hsvLoanHeader);

        isBackPressed = false;

       /* rvCreditCheckLoans.setLayoutManager(new LinearLayoutManager(requireContext()));

        adapter = new CreditCheckLoanAdapter(requireContext(), loanList);
        rvCreditCheckLoans.setAdapter(adapter);*/


        LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext());

        rvCreditCheckLoans.setLayoutManager(layoutManager);

        adapter = new CreditCheckLoanAdapter(requireContext(), loanList, hsvLoanHeader);

        rvCreditCheckLoans.setAdapter(adapter);

        setupBackButton();

        requireActivity()
                .getOnBackPressedDispatcher()
                .addCallback(
                        getViewLifecycleOwner(),
                        new OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                navigateBack();
                            }
                        }
                );
        backbtn.setOnClickListener(v -> {

            if (isAdded()) {
                requireActivity()
                        .getSupportFragmentManager()
                        .popBackStack();
            }
        });
        if (previewbtn != null) previewbtn.setOnClickListener(v -> startReport(false));
        if (printbtn != null) printbtn.setOnClickListener(v -> startReport(true));
        if (memberID <= 0 || orgID <= 0) {
            Toast.makeText(requireContext(), "Invalid Member ID or Org ID", Toast.LENGTH_LONG).show();
            return view;
        }
        getCreditCheckDetails();

        return view;


    }

    private void setupBackButton() {

        if (backbtn == null) {
            return;
        }

        backbtn.setOnClickListener(v -> navigateBack());
    }

    private void navigateBack() {

        if (isBackPressed || !isAdded()) {
            return;
        }
        androidx.fragment.app.FragmentManager fm = getParentFragmentManager();
        if (fm.isStateSaved()) {
            return;
        }
        isBackPressed = true;
        if (backbtn != null) {
            backbtn.setEnabled(false);
        }

        if (fm.getBackStackEntryCount() > 0) {
            fm.popBackStack();
        } else {
            isBackPressed = false;

            if (backbtn != null) {
                backbtn.setEnabled(true);
            }

//            Log.w(TAG, "No fragment in back stack to return to");
        }
    }

    private void getCreditCheckDetails() {

        final Context appContext = requireContext().getApplicationContext();

        final long requestedMemberID = memberID;
        final long requestedOrgID = orgID;

        new Thread(() -> {
            ArrayList<CreditCheckLoan> resultList = new ArrayList<>();
            String cbStatus = "-";
            String cbScore = "-";
            String activeLoans = "-";
            String totalBalance = "-";
            String lastLoanStatus = "-";
            String checkedDate = "-";
            String memberName = "-";
            String SavingAccNo = "-";
            String currentbal = "-";
            String emitotal = "-";

            boolean recordFound = false;
            String errorMessage = null;

            ufinDbHelper dbHelper = null;
            SQLiteDatabase db = null;

            try {

                dbHelper = new ufinDbHelper(appContext);
                db = dbHelper.getReadableDatabase();

                String[] memberDetails = getMemberDetails(db, requestedMemberID);

                memberName = memberDetails[0];
                SavingAccNo = memberDetails[1];

                String selection = ufinDbContract.MemberCBStatusAuto.COLUMN_MemberID
                        + " = ? AND "
                        + ufinDbContract.MemberCBStatusAuto.COLUMN_Org_ID
                        + " = ?";

                String[] selectionArgs = {
                        String.valueOf(requestedMemberID),
                        String.valueOf(requestedOrgID)
                };

                try (Cursor cursor = db.query(
                        ufinDbContract.MemberCBStatusAuto.TABLE_NAME,
                        null,
                        selection,
                        selectionArgs,
                        null,
                        null,
                        null
                )) {

                    Log.i(TAG, "MemberID: " + requestedMemberID);
                    Log.i(TAG, "OrgID: " + requestedOrgID);
                    Log.i(TAG, "Rows found: " + cursor.getCount());

                    if (cursor.moveToFirst()) {

                        recordFound = true;

                        // Summary values
                        cbStatus = getColumnValue(
                                cursor,
                                ufinDbContract.MemberCBStatusAuto.COLUMN_CBStatus
                        );

                        cbScore = getColumnValue(
                                cursor,
                                ufinDbContract.MemberCBStatusAuto.COLUMN_CBScore
                        );

                        activeLoans = getColumnValue(
                                cursor,
                                ufinDbContract.MemberCBStatusAuto.COLUMN_NoOfActiveLoans
                        );

                        totalBalance = getColumnValue(
                                cursor,
                                ufinDbContract.MemberCBStatusAuto.COLUMN_TotalLoanBalance
                        );

                        lastLoanStatus = getColumnValue(
                                cursor,
                                ufinDbContract.MemberCBStatusAuto.COLUMN_LastLoanStatus
                        );

                        checkedDate = getColumnValue(
                                cursor,
                                ufinDbContract.MemberCBStatusAuto.COLUMN_Checked_Date
                        );
                        currentbal = getColumnValue(cursor,ufinDbContract.MemberCBStatusAuto.COLUMN_CurrentBalance);
                        emitotal = getColumnValue(cursor,ufinDbContract.MemberCBStatusAuto.COLUMN_InstallamentAmount);

                        do {

                            CreditCheckLoan loan = new CreditCheckLoan();

                            loan.setMfiName(getColumnValue(cursor, ufinDbContract.MemberCBStatusAuto.COLUMN_MFIname /*+ MFI_NAME_SUFFIX*/));
//                            loan.setMfiName("Ujjivan small  Finance Annapurna MicroFinance LTD" + MFI_NAME_SUFFIX);

                            loan.setLoanStatus(getColumnValue(
                                    cursor,
                                    ufinDbContract.MemberCBStatusAuto.COLUMN_LoanStatus
                            ));

                            loan.setLoanType(getColumnValue(
                                    cursor,
                                    ufinDbContract.MemberCBStatusAuto.COLUMN_LoanType
                            ));

                            loan.setOwnGuarantor(getColumnValue(
                                    cursor,
                                    ufinDbContract.MemberCBStatusAuto.COLUMN_OwnGuarantor
                            ));

                            loan.setLoanStartDate(getColumnValue(
                                    cursor,
                                    ufinDbContract.MemberCBStatusAuto.COLUMN_LoanStartSate
                            ));

                            loan.setDisbursementAmount(getColumnValue(
                                    cursor,
                                    ufinDbContract.MemberCBStatusAuto.COLUMN_DisbursementAmout
                            ));

                            loan.setInstallmentAmount(getColumnValue(
                                    cursor,
                                    ufinDbContract.MemberCBStatusAuto.COLUMN_InstallamentAmount
                            ));

                            loan.setCurrentBalance(getColumnValue(
                                    cursor,
                                    ufinDbContract.MemberCBStatusAuto.COLUMN_CurrentBalance
                            ));

                            loan.setDelinquentAmount(getColumnValue(
                                    cursor,
                                    ufinDbContract.MemberCBStatusAuto.COLUMN_DelinquentAmount
                            ));

                            loan.setWriteOffAmount(getColumnValue(
                                    cursor,
                                    ufinDbContract.MemberCBStatusAuto.COLUMN_WriteOffAmount
                            ));

                            resultList.add(loan);

                        } while (cursor.moveToNext());
                    }
                }

            } catch (Exception e) {

                Log.e(TAG, "Failed to read CB details", e);
                errorMessage = e.getMessage();

            } finally {

                if (db != null && db.isOpen()) {
                    db.close();
                }

                if (dbHelper != null) {
                    dbHelper.close();
                }
            }

            // Make final copies for UI thread
            final ArrayList<CreditCheckLoan> finalResultList = new ArrayList<>(resultList);

            final String finalCBStatus = cbStatus;
            final String finalCBScore = cbScore;
            final String finalActiveLoans = activeLoans;
            final String finalTotalBalance = totalBalance;
            final String finalLastLoanStatus = lastLoanStatus;
            final String finalCheckedDate = checkedDate;
            final boolean finalRecordFound = recordFound;
            final String finalErrorMessage = errorMessage;
            final String finalMemberName = memberName;
            final String finalSavingAccNo = SavingAccNo;
            final String finalcurrentbal = currentbal;
            final String finalemiTotal = emitotal;

            mainHandler.post(() -> {

                if (!isAdded() || getView() == null) {
                    return;
                }

                if (finalErrorMessage != null) {
                    Toast.makeText(requireContext(), "Unable to load CB details", Toast.LENGTH_LONG).show();
                    return;
                }

                loanList.clear();
                loanList.addAll(finalResultList);

                if (adapter != null) {
                    adapter.notifyDataSetChanged();
                }

                if (!finalRecordFound) {

                    showEmptySummary();

                    Toast.makeText(requireContext(), "No CB details found for this member", Toast.LENGTH_LONG).show();
                    return;
                }

//                setTextIfAvailable(tvCBStatus, finalCBStatus);
                setTextIfAvailable(tvCBScore, finalCBScore);
                setTextIfAvailable(tvActiveLoans, finalActiveLoans);
                setTextIfAvailable(tvTotalLoanBalance, finalTotalBalance);
                setTextIfAvailable(tvLastLoanStatus, finalLastLoanStatus);
                setTextIfAvailable(tvCheckedDate, finalCheckedDate);
                setTextIfAvailable(tvMemberName, finalMemberName);
                setTextIfAvailable(tvSavingAccountNo, finalSavingAccNo);
                setTextIfAvailable(tvCurrentbalance ,finalcurrentbal);
                setTextIfAvailable(tvSummaryEmiTotal,finalemiTotal);
                cbActiveLoans = finalActiveLoans;
                cbTotalBalance = "-".equals(finalTotalBalance) ? finalcurrentbal : finalTotalBalance;
                cbStatusText = finalCBStatus;

                if (finalResultList.isEmpty()) {
                    Toast.makeText(requireContext(), "CB summary loaded, but no loan details found", Toast.LENGTH_LONG).show();}

                Log.i(TAG, "CB details loaded. Loan rows: " + finalResultList.size());
            });

        }).start();
    }


    // ------------------------------------------------------------ Preview / Print (PDF)
    private static final int PDF_W = 576;          // same page width as the other receipts / forms
    private static final int ROW_H = 32;
    private static final int CARD_ROWS = 10;
    private static final int CARD_H = ROW_H * CARD_ROWS + 24;
    private static final int CARD_GAP = 16;
    private static final int BOTTOM_SPACE = 160;   // blank space after the last line (printer cuts the end)

    private static final String[] DECLARATION = {
            "सभासदाचे निवेदन:",
            "1) मी वरील संस्थांचे कर्ज घेतलेले आहे. त्यामध्ये थकीत रक्कम नाही. थकीत रक्कम असेल तर मी भरून काढेन.",
            "2) अन्नपूर्णा मधून आता मला कर्ज मिळत आहे.",
            "3) माझ्या नावावरील एकूण कर्ज रक्कम आज रोजी क्रेडिट ब्युरोला जेवढ्या संस्थांची कर्ज रक्कम दिसत आहे + अन्नपूर्णाकडून मी आता घेणारी कर्ज रक्कम एवढीच असणार आहे.",
            "4)सर्व कर्ज फिटेपर्यंत मी आणखी कोणत्याही संस्थांचे कर्ज घेणार नाही.",
            "5) माझ्या उत्पन्नातील ५०% रक्कम मला घरखर्चाला वापरता येईल एवढेच कर्ज मी घेतलेले आहे. हे मी सत्य प्रतिज्ञेवर कथन करीत आहे.",
            "वरील माहिती आज मला एल.एस.ओ. ताईंनी दिली. मला मान्य आहे. या विषयी माझी काहीही तक्रार नाही."};

    private void startReport(boolean print) {
        if (!isAdded()) return;
        if (loanList.isEmpty()) {
            Toast.makeText(requireContext(), "No loan details to show", Toast.LENGTH_LONG).show();
            return;
        }
        final ArrayList<CreditCheckLoan> copy = new ArrayList<>(loanList);
        if (print) {
            new AlertDialog.Builder(requireContext())
                    .setMessage("To Print: Check Printer is Connected,\nthen Press OK to Continue Print.\nPress Cancel to Abort.")
                    .setPositiveButton("OK", (d, w) -> createReport(copy, true))
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            createReport(copy, false);
        }
    }

    private void createReport(final ArrayList<CreditCheckLoan> loans, final boolean print) {
        final MainActivity ma = (MainActivity) requireActivity();
        final long mid = memberID;
        // values read on the UI thread
        final String[] ui = {
                ma.baseDir,
                ma.BranchName == null ? "" : ma.BranchName,
                ma.LoginID == null ? "" : ma.LoginID,
                cbActiveLoans, cbTotalBalance, cbStatusText,
                getString(R.string.Receipt_OrgName), getString(R.string.Receipt_OrgRegNo)};
        if (previewbtn != null) previewbtn.setEnabled(false);
        if (printbtn != null) printbtn.setEnabled(false);
        executorService.execute(() -> {
            final String path = buildPdf(loans, ui, mid, ma.getApplicationContext());
            mainHandler.post(() -> {
                if (previewbtn != null) previewbtn.setEnabled(true);
                if (printbtn != null) printbtn.setEnabled(true);
                if (!isAdded()) return;
                if (path == null) {
                    Toast.makeText(requireContext(), "Unable to create the PDF", Toast.LENGTH_LONG).show();
                } else if (print) {
                    ma.disconnectPrinter();
                    if (!ma.checkPrinter()) {
                        Toast.makeText(requireContext(),
                                "Printer Not Connected.\nPress Cancel and Retry.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    ma.printPDF(path);
                } else {
                    openPdf(ma, path);
                }
            });
        });
    }

    private void openPdf(MainActivity ma, String path) {
        try {
            Uri uri = FileProvider.getUriForFile(ma.getApplicationContext(),
                    ma.getApplicationContext().getPackageName() + ".provider", new File(path));
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/pdf");
            intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "Unable to open the PDF", e);
            Toast.makeText(requireContext(), "No PDF viewer found", Toast.LENGTH_LONG).show();
        }
    }

    /** Member / group data of the promotion list row: {name, savingAcc, centerID, groupID}. */
    private String[] readReportMember(Context ctx, long mid) {
        String[] r = {"", "", "", ""};
        SQLiteDatabase db = null;
        try {
            db = new ufinDbHelper(ctx).getReadableDatabase();
            try (Cursor c = db.query(ufinDbContract.PunarbhetSchedule.TABLE_NAME,
                    new String[]{ufinDbContract.PunarbhetSchedule.COLUMN_NAME_MemberName,
                            ufinDbContract.PunarbhetSchedule.COLUMN_NAME_SavingAccNo,
                            ufinDbContract.PunarbhetSchedule.COLUMN_NAME_CenterID,
                            ufinDbContract.PunarbhetSchedule.COLUMN_NAME_GroupID},
                    ufinDbContract.PunarbhetSchedule.COLUMN_NAME_MemberID + " = ?",
                    new String[]{String.valueOf(mid)}, null, null, null)) {
                if (c.moveToFirst()) {
                    for (int i = 0; i < 4; i++) r[i] = c.isNull(i) ? "" : c.getString(i);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "readReportMember", e);
        } finally {
            if (db != null && db.isOpen()) db.close();
        }
        return r;
    }

    private static String nz(String v) {
        return (v == null || v.trim().isEmpty() || v.trim().equals("-")) ? "0" : v.trim();
    }

    private static String cut10(String v) {
        return v != null && v.length() > 10 ? v.substring(0, 10) : (v == null ? "" : v);
    }

    /**
     * Credit Check report: header, member / group lines, CB remark, other institutions (count, balance),
     * one card per loan, member declaration and signatures. One tall page (same style as the other PDFs).
     * ui = {baseDir, branch, loginId, activeLoans, totalBalance, cbStatus, orgName, orgRegNo}.
     */
    private String buildPdf(ArrayList<CreditCheckLoan> loans, String[] ui, long mid, Context ctx) {
        PdfDocument document = new PdfDocument();
        try {
            File dir = new File(ui[0] + "/data/cbreport");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, mid + ".pdf");

            String[] m = readReportMember(ctx, mid);   // name, account, center, group
            // credit bureau remark = CBStatus of the CB record (MemberCBStatusAuto)
            String remark = ui[5];
            if (remark == null || remark.trim().equals("-")) remark = "";

            // pass 1 only measures the height, pass 2 draws
            // extra blank space at the bottom, so the printer does not cut the last lines
            int pageHt = (int) Math.ceil(drawReport(null, loans, ui, m, remark)) + BOTTOM_SPACE;
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(PDF_W, pageHt, 1).create();
            PdfDocument.Page page = document.startPage(info);
            Canvas canvas = page.getCanvas();
            canvas.drawColor(Color.WHITE);
            drawReport(canvas, loans, ui, m, remark);
            document.finishPage(page);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                document.writeTo(fos);
            }
            return out.getAbsolutePath();
        } catch (Exception e) {
            Log.e(TAG, "PDF failed", e);
            return null;
        } finally {
            document.close();
        }
    }

    /** Draws the report (canvas == null: only measures). Returns the used height. */
    private float drawReport(Canvas canvas, ArrayList<CreditCheckLoan> loans, String[] ui, String[] m, String remark) {
        TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.BLACK);
        text.setTypeface(Typeface.create("Arial", Typeface.NORMAL));
        text.setTextSize(24);
        Paint line = new Paint();
        line.setColor(Color.BLACK);
        line.setStrokeWidth(3f);

        // organisation header (same strings as the other receipts)
        float y = 40;
        if (canvas != null) {
            canvas.drawText(ui[6], Math.max(0, (PDF_W - text.measureText(ui[6])) / 2), y, text);
            canvas.drawText(ui[7], Math.max(0, (PDF_W - text.measureText(ui[7])) / 2), y + 40, text);
            canvas.drawLine(5, 95, 570, 95, line);
        }
        String date = new SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH).format(new Date());
        y = 120;
        if (canvas != null) {
            canvas.drawText(date, 0, y, text);
            canvas.drawText("क्रेडिट ब्युरो रिपोर्ट", 200, y, text);
            canvas.drawText("ब्रँच", 0, 160, text);
            canvas.drawText(":" + ui[1], 120, 160, text);
            canvas.drawText("LSO", 0, 190, text);
            canvas.drawText(":" + ui[2], 120, 190, text);
            canvas.drawText("सेंटर ID", 0, 220, text);
            canvas.drawText(":" + cut10(m[2]), 120, 220, text);
            canvas.drawText("ग्रुप ID", 295, 220, text);
            canvas.drawText(":" + cut10(m[3]), 400, 220, text);
            canvas.drawText("खाते क्र.", 0, 250, text);
            canvas.drawText(":" + (m[1] == null ? "" : m[1]), 120, 250, text);
            canvas.drawText("सभासद", 0, 280, text);
            canvas.drawText(":" + (m[0] == null ? "" : m[0]), 120, 280, text);
            // credit bureau remark (underlined) with a thick line below
            text.setUnderlineText(true);
            canvas.drawText("क्रेडिट ब्युरो रिमार्क: " + remark, 0, 318, text);
            text.setUnderlineText(false);
            canvas.drawLine(0, 332, 400, 332, line);
            canvas.drawText("इतर संस्थांची चालू कर्ज", 0, 366, text);
            canvas.drawText(": " + nz(ui[3]), 300, 366, text);
            canvas.drawText("इतर संस्थांची कर्ज बाकी रक्कम", 0, 396, text);
            canvas.drawText(": " + nz(ui[4]), 300, 396, text);
        }
        y = 412;

        // one card per loan (label : value)
        Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        label.setColor(Color.BLACK);
        label.setTextSize(22);
        label.setTypeface(Typeface.create("Arial", Typeface.BOLD));
        Paint value = new Paint(Paint.ANTI_ALIAS_FLAG);
        value.setColor(Color.BLACK);
        value.setTextSize(22);
        value.setTypeface(Typeface.create("Arial", Typeface.NORMAL));
        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setColor(Color.BLACK);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(2f);
        final float xLabel = 14, xColon = 245, xValue = 262, maxValW = PDF_W - xValue - 14;
        String[] names = {"MFI Name", "Loan Status", "Loan Type", "Own / Guarantor", "Loan Start Date",
                "Disbursement Amount", "Installment Amount", "Current Balance",
                "Delinquent Amount", "Write Off Amount"};
        TextPaint valueTp = new TextPaint(value);
        for (int i = 0; i < loans.size(); i++) {
            CreditCheckLoan l = loans.get(i);
            String[] vals = {l.getMfiName(), l.getLoanStatus(), l.getLoanType(), l.getOwnGuarantor(),
                    l.getLoanStartDate(), l.getDisbursementAmount(), l.getInstallmentAmount(),
                    l.getCurrentBalance(), l.getDelinquentAmount(), l.getWriteOffAmount()};
            // long values (e.g. a long MFI name) wrap onto the next lines inside the card
            StaticLayout[] sls = new StaticLayout[names.length];
            float cardH = 24;
            for (int r = 0; r < names.length; r++) {
                String v = vals[r] == null ? "" : String.valueOf(vals[r]);
                sls[r] = StaticLayout.Builder.obtain(v, 0, v.length(), valueTp, (int) maxValW)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
                cardH += Math.max(ROW_H, sls[r].getHeight() + 8);
            }
            if (canvas != null) {
                canvas.drawRoundRect(new RectF(4, y, PDF_W - 4, y + cardH), 12, 12, border);
                float rowTop = y + 12;
                for (int r = 0; r < names.length; r++) {
                    float by = rowTop + 24;
                    canvas.drawText(names[r], xLabel, by, label);
                    canvas.drawText(":", xColon, by, label);
                    canvas.save();
                    canvas.translate(xValue, by - sls[r].getLineBaseline(0));
                    sls[r].draw(canvas);
                    canvas.restore();
                    rowTop += Math.max(ROW_H, sls[r].getHeight() + 8);
                }
            }
            y += cardH + CARD_GAP;
        }
        y += 10;

        // member declaration (wrapped text)
        text.setTextSize(22);
        for (String para : DECLARATION) {
            StaticLayout sl = StaticLayout.Builder.obtain(para, 0, para.length(), text, PDF_W)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).build();
            if (canvas != null) {
                canvas.save();
                canvas.translate(0, y);
                sl.draw(canvas);
                canvas.restore();
            }
            y += sl.getHeight() + 6;
        }

        // signatures and the closing line
        y += 70;
        if (canvas != null) {
            canvas.drawText("(सभासदाची सही)", 0, y, text);
            canvas.drawText("(एल.एस.ओ.ची सही)", 360, y, text);
            canvas.drawLine(0, y + 30, PDF_W, y + 30, line);
        }
        return y + 30;
    }

    private void showEmptySummary() {

        setTextIfAvailable(tvCBStatus, "-");
        setTextIfAvailable(tvCBScore, "-");
        setTextIfAvailable(tvActiveLoans, "-");
        setTextIfAvailable(tvTotalLoanBalance, "-");
        setTextIfAvailable(tvLastLoanStatus, "-");
        setTextIfAvailable(tvCheckedDate, "-");
    }


    private String getColumnValue(
            Cursor cursor,
            String columnName) {

        int index = cursor.getColumnIndex(columnName);

        if (index == -1 || cursor.isNull(index)) {
            return "-";
        }

        String value = cursor.getString(index);

        if (value == null || value.trim().isEmpty()) {
            return "-";
        }

        return value;
    }



    private void setTextIfAvailable(
            TextView textView,
            String value) {

        if (textView == null) {
            return;
        }

        if (value == null || value.trim().isEmpty()) {
            textView.setText("-");
        } else {
            textView.setText(value);
        }
    }

    private String[] getMemberDetails(
            SQLiteDatabase db,
            long memberID) {

        String memberName = "-";
        String savingAccNo = "-";

        String selection = ufinDbContract.PunarbhetSchedule.COLUMN_NAME_MemberID + " = ?";

        String[] selectionArgs = {
                String.valueOf(memberID)
        };

        try (Cursor cursor = db.query(
                ufinDbContract.PunarbhetSchedule.TABLE_NAME,
                new String[]{
                        ufinDbContract.PunarbhetSchedule.COLUMN_NAME_MemberName,
                        ufinDbContract.PunarbhetSchedule.COLUMN_NAME_SavingAccNo
                },
                selection,
                selectionArgs,
                null,
                null,
                null
        )) {

            if (cursor.moveToFirst()) {

                memberName = getColumnValue(
                        cursor,
                        ufinDbContract.PunarbhetSchedule.COLUMN_NAME_MemberName
                );

                savingAccNo = getColumnValue(
                        cursor,
                        ufinDbContract.PunarbhetSchedule.COLUMN_NAME_SavingAccNo
                );

                Log.e(TAG, "getMemberDetails: "+ memberName+savingAccNo );
            }
        }

        return new String[]{memberName, savingAccNo};
    }

    @Override
    public void onDestroyView() {

        mainHandler.removeCallbacksAndMessages(null);

        if (rvCreditCheckLoans != null) {
            rvCreditCheckLoans.setAdapter(null);
        }

        rvCreditCheckLoans = null;
        backbtn = null;
        previewbtn = null;
        printbtn = null;

        tvCBStatus = null;
        tvCBScore = null;
        tvActiveLoans = null;
        tvTotalLoanBalance = null;
        tvLastLoanStatus = null;
        tvCheckedDate = null;

        adapter = null;

        super.onDestroyView();
    }
}