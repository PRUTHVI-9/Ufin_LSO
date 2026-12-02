package com.example.ufin_lso;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class ufinDbHelper extends SQLiteOpenHelper {
//adb -d shell "run-as com.example.ufin_lso cat /data/data/com.example.ufin_lso/databases/ufin.db" > ufin.db

//  Steps to read database on pc
//    $ adb -s <DEVICE_ID> shell
//    $ run-as package.name
//    $ chmod 666 databases/dbname.db
//    $ exit
//    $ cp /data/data/package.name/databases/dbname.db /sdcard/dbname.db
//    $ exit
//    $ adb pull /sdcard/dbname.db ./dbname.db

    // If you change the database schema, you must increment the database version.
//    DATABASE_VERSION history: ... 32, 33, 34, 35 (bmp 29-Sep-26)
//bmp 01-Dec-26
    public static final int DATABASE_VERSION = 36;
//bmp 01-Dec-26

    public static final String DATABASE_NAME = "ufin.db";

    public ufinDbHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onDowngrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        onUpgrade(db, oldVersion, newVersion);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        switch(oldVersion) {
            // we want all updates, so no break statement here...
            case 32:
                dbMigrateVersion32To33(db);
            case 33:
                dbMigrateVersion33To34(db);
            case 34:
                dbMigrateVersion34To35(db);
            case 35:
                dbMigrateVersion35To36(db);
        }
    }

    // Helper: adds columns to a table, ignores errors (e.g. column already exists)
    private void addColumns(SQLiteDatabase db, String tableName, String[] newColumns) {
        String alterTableQuery = "ALTER TABLE " + tableName + " ADD COLUMN ";
        db.beginTransaction();
        try {
            for (String column : newColumns) {
                try {
                    db.execSQL(alterTableQuery + column);
                } catch (Exception e) {
                    System.out.println(e.getMessage());
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // Helper: executes a CREATE TABLE statement, ignores errors (e.g. table already exists)
    private void createTable(SQLiteDatabase db, String sql) {
        try {
            db.execSQL(sql);
        } catch (Exception e) {
            System.out.println(e.getMessage());
        }
    }

    void dbMigrateVersion32To33(SQLiteDatabase db) {
//bmp 07-Jul-26
        createTable(db, ufinDbContract.OnlinePaymentApps.SQL_CREATE_ONLINE_PAYMENT_APPS_MASTER);
        createTable(db, ufinDbContract.MemberTransaction.SQL_CREATE_MEMBER_TRANSACTION);
        createTable(db, ufinDbContract.RDTransaction.SQL_CREATE_RD_TRANSACTION);
//bmp 07-Jul-26
        String[] newColumns = {
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalValueOnline + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalValueCash + " INTEGER",
//bmp 07-Jul-26
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashEMIReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashEMIReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashADHPReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashADHPReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashRDReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashRDReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashAdditionalRepayReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashAdditionalRepayReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashPreClosureAdditionalEMIReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashPreClosureAdditionalEMIReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashADHPExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashADHPExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashNewRDExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashNewRDExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashFDExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashFDExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashJLGExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashJLGExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashReprintChargesExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalCashReprintChargesExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineEMIReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineEMIReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineADHPReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineADHPReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineRDReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineRDReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineAdditionalRepayReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineAdditionalRepayReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlinePreClosureAdditionalEMIReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlinePreClosureAdditionalEMIReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineADHPExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineADHPExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineNewRDExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineNewRDExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineFDExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineFDExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineJLGExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineJLGExtraReceiptsValue + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineReprintChargesExtraReceiptsCount + " INTEGER",
                ufinDbContract.CollectionSummary.COLUMN_NAME_TotalOnlineReprintChargesExtraReceiptsValue + " INTEGER",
//bmp 07-Jul-26
        };
        addColumns(db, ufinDbContract.CollectionSummary.TABLE_NAME, newColumns);

        String[] newColumns2 = {
                ufinDbContract.CenterCollection.COLUMN_NAME_TotalOnlineCollection + " INTEGER",
                ufinDbContract.CenterCollection.COLUMN_NAME_TotalCollection + " INTEGER",
//bmp 14-May-26
                ufinDbContract.CenterCollection.COLUMN_NAME_TotalCollectionValue + " INTEGER",
//bmp 14-May-26
        };
        addColumns(db, ufinDbContract.CenterCollection.TABLE_NAME, newColumns2);

        createTable(db, ufinDbContract.OnlineCollection.SQL_CREATE_ONLINE_COLLECTION);
//bmp 07-Jul-26
        String[] newColumns3 = {
                ufinDbContract.MemberRecovery.COLUMN_NAME_MemberStatus + " INTEGER",
        };
        addColumns(db, ufinDbContract.MemberRecovery.TABLE_NAME, newColumns3);
//bmp 07-Jul-26
    }

    void dbMigrateVersion33To34(SQLiteDatabase db) {
        String[] newColumns1 = {
                ufinDbContract.NewGroupInfo.COLUMN_NAME_MemberCount + " INTEGER",
        };
        addColumns(db, ufinDbContract.NewGroupInfo.TABLE_NAME, newColumns1);
    }

    void dbMigrateVersion34To35(SQLiteDatabase db) {
        String[] newColumns1 = {
                ufinDbContract.UserForTabMaster.COLUMN_NAME_PaymentGatewayUsername + " TEXT",
                ufinDbContract.UserForTabMaster.COLUMN_NAME_PaymentGatewayPassword + " TEXT",
        };
        addColumns(db, ufinDbContract.UserForTabMaster.TABLE_NAME, newColumns1);

        String[] newColumns2 = {
                ufinDbContract.MemberTransaction.COLUMN_NAME_OnlinePaymentUPIID + " TEXT",
        };
        addColumns(db, ufinDbContract.MemberTransaction.TABLE_NAME, newColumns2);

        String[] newColumns3 = {
                ufinDbContract.RDTransaction.COLUMN_NAME_OnlinePaymentUPIID + " TEXT",
        };
        addColumns(db, ufinDbContract.RDTransaction.TABLE_NAME, newColumns3);

        String[] newColumns4 = {
                ufinDbContract.OnlineCollection.COLUMN_NAME_OnlinePaymentUPIID + " TEXT",
        };
        addColumns(db, ufinDbContract.OnlineCollection.TABLE_NAME, newColumns4);
    }

    //bmp 01-Dec-26 : MemberCBStatusAuto table (CB Check)
    void dbMigrateVersion35To36(SQLiteDatabase db) {
        createTable(db, ufinDbContract.MemberCBStatusAuto.SQL_CREATE_CB_AUTO);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        createTable(db, ufinDbContract.OrgStructureMaster.SQL_CREATE_ORG_STRUCTURE_MASTER);
        createTable(db, ufinDbContract.UserForTabMaster.SQL_CREATE_USER_FORTAB_MASTER);
        createTable(db, ufinDbContract.LoanRulesMaster.SQL_CREATE_LOAN_RULES_MASTER);
        createTable(db, ufinDbContract.StateMaster.SQL_CREATE_STATE_MASTER);
        createTable(db, ufinDbContract.ReligionMaster.SQL_CREATE_RELIGION_MASTER);
        createTable(db, ufinDbContract.RelationMaster.SQL_CREATE_RELATION_MASTER);
        createTable(db, ufinDbContract.QualificationMaster.SQL_CREATE_QUALIFICATION_MASTER);
        createTable(db, ufinDbContract.DocumentMaster.SQL_CREATE_DOCUMENT_MASTER);
        createTable(db, ufinDbContract.MaritalStatusMaster.SQL_CREATE_MARITALSTATUS_MASTER);
        createTable(db, ufinDbContract.HealthProblemMaster.SQL_CREATE_HEALTHPROBLEM_MASTER);
        createTable(db, ufinDbContract.HabbitAddictionMaster.SQL_CREATE_HABBITADDICTION_MASTER);
        createTable(db, ufinDbContract.BusinessMaster.SQL_CREATE_BUSINESS_MASTER);
        createTable(db, ufinDbContract.BankMaster.SQL_CREATE_BANK_MASTER);
        createTable(db, ufinDbContract.BankBranchMaster.SQL_CREATE_BANK_BRANCH_MASTER);
        createTable(db, ufinDbContract.CasteMaster.SQL_CREATE_CASTE_MASTER);
        createTable(db, ufinDbContract.ReasonMaster.SQL_CREATE_REASON_MASTER);
        createTable(db, ufinDbContract.LoanProductsMaster.SQL_CREATE_LOAN_PRODUCTS_MASTER);
        createTable(db, ufinDbContract.LoanProductDetailsMaster.SQL_CREATE_LOAN_PRODUCT_DETAILS_MASTER);
        createTable(db, ufinDbContract.OtherBorrowingSourcesMaster.SQL_CREATE_OTHER_BORROWING_SOURCES_MASTER);
        createTable(db, ufinDbContract.LoanUtilizationMaster.SQL_CREATE_LOAN_UTILIZATION_MASTER);

        createTable(db, ufinDbContract.MemberData.SQL_CREATE_MEMBER_DATA);
        createTable(db, ufinDbContract.MemberFamilyDetails.SQL_CREATE_MEMBER_FAMILY_DETAILS);
        createTable(db, ufinDbContract.PersonalImpactInfo.SQL_CREATE_PERSONAL_IMPACT_INFO);
        createTable(db, ufinDbContract.FamilyImpactInfo.SQL_CREATE_FAMILY_IMPACT_INFO);
        createTable(db, ufinDbContract.MemberAddress.SQL_CREATE_MEMBER_ADDRESS);
        createTable(db, ufinDbContract.MemberDocRcvd.SQL_CREATE_MEMBER_DOCUMENTS);
        createTable(db, ufinDbContract.DocumentPhoto.SQL_CREATE_DOCUMENT_PHOTO);
        createTable(db, ufinDbContract.NomineeDetails.SQL_CREATE_NOMINEE_DETAILS);
        createTable(db, ufinDbContract.OtherNominee.SQL_CREATE_OTHER_NOMINEE);
        createTable(db, ufinDbContract.MemberImpactAnswer.SQL_CREATE_MEMBER_IMPACT_ANSWERS);
        createTable(db, ufinDbContract.NewGroupInfo.SQL_CREATE_NEWGROUP_INFO);
        createTable(db, ufinDbContract.NewGroupMemberInfo.SQL_CREATE_NEWGROUPMEMBER_INFO);
        createTable(db, ufinDbContract.MemberAdditionalDetails.SQL_CREATE_MEMBER_ADDITIONAL_DETAILS);
        createTable(db, ufinDbContract.OrgStructure.SQL_CREATE_TD_ORG_STRUCTURE);
        createTable(db, ufinDbContract.TablesToSync.SQL_CREATE_TABLES_TO_SYNC);
        createTable(db, ufinDbContract.RecordsToSync.SQL_CREATE_RECORDS_TO_SYNC);
        createTable(db, ufinDbContract.MessagesInbox.SQL_CREATE_MESSAGES_INBOX);
        createTable(db, ufinDbContract.PunarbhetSchedule.SQL_CREATE_PUNARBHET_SCHEDULE);
        createTable(db, ufinDbContract.PunarbhetVisitDetailsMatser.SQL_CREATE_PUNARBHET_VISITDETAILS_MASTER);
        createTable(db, ufinDbContract.MemberRecovery.SQL_CREATE_MEMBER_RECOVERY);
//bmp 08-Jun-26
        createTable(db, ufinDbContract.MemberTransaction.SQL_CREATE_MEMBER_TRANSACTION);
//bmp 08-Jun-26
        createTable(db, ufinDbContract.RDReceipts.SQL_CREATE_RD_RECEIPTS);
        createTable(db, ufinDbContract.RDTransaction.SQL_CREATE_RD_TRANSACTION);
        createTable(db, ufinDbContract.OnlinePaymentApps.SQL_CREATE_ONLINE_PAYMENT_APPS_MASTER);
        createTable(db, ufinDbContract.CenterCollection.SQL_CREATE_CENTER_COLLECTION);
        createTable(db, ufinDbContract.CollectionSummary.SQL_CREATE_COLLECTION_SUMMARY);
        createTable(db, ufinDbContract.OnlineCollection.SQL_CREATE_ONLINE_COLLECTION);
        createTable(db, ufinDbContract.ActivitySchedule.SQL_CREATE_ACTIVITY_SCHEDULE);
        createTable(db, ufinDbContract.OtherMFIData.SQL_CREATE_OTHER_MFI_DATA);
        createTable(db, ufinDbContract.SearchMemberData.SQL_CREATE_SEARCH_MEMBERDATA);
        createTable(db, ufinDbContract.CreditValidityCheck.SQL_CREATE_CREDIT_VALIDITY_CHECK);

        //bmp 01-Dec-26 : CB Check table (fresh install sathi)
        createTable(db, ufinDbContract.MemberCBStatusAuto.SQL_CREATE_CB_AUTO);

        onUpgrade(db, 1, DATABASE_VERSION);
    }
}