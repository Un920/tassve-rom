package com.tassve.contacts;

import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Email;
import android.provider.ContactsContract.CommonDataKinds.Event;
import android.provider.ContactsContract.CommonDataKinds.Note;
import android.provider.ContactsContract.CommonDataKinds.Organization;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.RawContacts;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lean zero-dependency vCard 3.0 exporter and importer for TassVE Contacts.
 */
final class VCardCodec {
    private static final class Card {
        String fn = "", given = "", family = "", middle = "", prefix = "", suffix = "";
        String org = "", title = "", adr = "", bday = "", note = "";
        final List<String[]> phones = new ArrayList<String[]>();
        final List<String[]> emails = new ArrayList<String[]>();
    }

    private VCardCodec() {}

    static int exportAll(Context c, OutputStream out) throws IOException {
        ContentResolver cr = c.getContentResolver();
        Map<Long, Card> cards = new LinkedHashMap<Long, Card>();
        Cursor cc = null;
        try {
            cc = cr.query(ContactsContract.Contacts.CONTENT_URI,
                    new String[] { ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME },
                    null, null, ContactsContract.Contacts.DISPLAY_NAME + " ASC");
            if (cc != null) {
                while (cc.moveToNext()) {
                    Card card = new Card();
                    card.fn = safe(cc.getString(1));
                    cards.put(Long.valueOf(cc.getLong(0)), card);
                }
            }
        } catch (Throwable ignored) {} finally { if (cc != null) cc.close(); }

        if (!cards.isEmpty()) {
            Cursor dc = null;
            try {
                dc = cr.query(Data.CONTENT_URI,
                        new String[] { Data.CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4, Data.DATA5, Data.DATA6 },
                        null, null, Data._ID + " ASC");
                if (dc != null) {
                    while (dc.moveToNext()) {
                        Card card = cards.get(Long.valueOf(dc.getLong(0)));
                        if (card == null) continue;
                        fillCardFromRow(card, dc);
                    }
                }
            } catch (Throwable ignored) {} finally { if (dc != null) dc.close(); }
        }

        BufferedWriter w = new BufferedWriter(new OutputStreamWriter(out, "UTF-8"));
        int count = 0;
        for (Card card : cards.values()) {
            if (card.fn.length() == 0 && card.given.length() == 0 && card.family.length() == 0 && card.phones.isEmpty()) {
                continue;
            }
            w.write(formatCard(card));
            count++;
        }
        w.flush();
        return count;
    }

    static String exportSingle(Context c, long contactId) {
        ContentResolver cr = c.getContentResolver();
        Card card = new Card();
        Cursor dc = null;
        try {
            dc = cr.query(Data.CONTENT_URI,
                    new String[] { Data.CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4, Data.DATA5, Data.DATA6 },
                    Data.CONTACT_ID + "=?", new String[] { String.valueOf(contactId) }, Data._ID + " ASC");
            if (dc != null) {
                while (dc.moveToNext()) fillCardFromRow(card, dc);
            }
        } catch (Throwable ignored) {} finally { if (dc != null) dc.close(); }
        if (card.fn.length() == 0) {
            card.fn = ContactsPrefs.formatDisplayName(card.given, card.family, "", ContactsPrefs.FORMAT_FIRST_FIRST);
        }
        return formatCard(card);
    }

    private static void fillCardFromRow(Card card, Cursor dc) {
        String mime = dc.getString(1);
        String d1 = safe(dc.getString(2));
        if (StructuredName.CONTENT_ITEM_TYPE.equals(mime)) {
            if (card.fn.length() == 0) card.fn = d1;
            card.given = safe(dc.getString(3));
            card.family = safe(dc.getString(4));
            card.prefix = safe(dc.getString(5));
            card.middle = safe(dc.getString(6));
            card.suffix = safe(dc.getString(7));
        } else if (Phone.CONTENT_ITEM_TYPE.equals(mime) && d1.length() > 0) {
            card.phones.add(new String[] { d1, phoneTypeToken(dc.getInt(3)) });
        } else if (Email.CONTENT_ITEM_TYPE.equals(mime) && d1.length() > 0) {
            card.emails.add(new String[] { d1, emailTypeToken(dc.getInt(3)) });
        } else if (Organization.CONTENT_ITEM_TYPE.equals(mime)) {
            card.org = d1;
            card.title = safe(dc.getString(5));
        } else if (StructuredPostal.CONTENT_ITEM_TYPE.equals(mime) && d1.length() > 0) {
            card.adr = d1;
        } else if (Event.CONTENT_ITEM_TYPE.equals(mime) && d1.length() > 0) {
            card.bday = d1;
        } else if (Note.CONTENT_ITEM_TYPE.equals(mime) && d1.length() > 0) {
            card.note = d1;
        }
    }

    private static String formatCard(Card c) {
        StringBuilder sb = new StringBuilder();
        sb.append("BEGIN:VCARD\r\n");
        sb.append("VERSION:3.0\r\n");
        String fn = c.fn.length() > 0 ? c.fn : (c.given + " " + c.family).trim();
        sb.append("N:").append(esc(c.family)).append(';').append(esc(c.given)).append(';')
                .append(esc(c.middle)).append(';').append(esc(c.prefix)).append(';').append(esc(c.suffix)).append("\r\n");
        sb.append("FN:").append(esc(fn)).append("\r\n");
        if (c.org.length() > 0) sb.append("ORG:").append(esc(c.org)).append("\r\n");
        if (c.title.length() > 0) sb.append("TITLE:").append(esc(c.title)).append("\r\n");
        for (String[] p : c.phones) {
            sb.append("TEL;TYPE=").append(p[1]).append(':').append(p[0]).append("\r\n");
        }
        for (String[] e : c.emails) {
            sb.append("EMAIL;TYPE=").append(e[1]).append(':').append(e[0]).append("\r\n");
        }
        if (c.adr.length() > 0) sb.append("ADR;TYPE=HOME:;;").append(esc(c.adr)).append(";;;;\r\n");
        if (c.bday.length() > 0) sb.append("BDAY:").append(c.bday).append("\r\n");
        if (c.note.length() > 0) sb.append("NOTE:").append(esc(c.note)).append("\r\n");
        sb.append("END:VCARD\r\n");
        return sb.toString();
    }

    static int importFromStream(Context c, InputStream in) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        List<String> unfolded = new ArrayList<String>();
        String line;
        while ((line = r.readLine()) != null) {
            if (line.length() > 0 && (line.charAt(0) == ' ' || line.charAt(0) == '\t') && !unfolded.isEmpty()) {
                int last = unfolded.size() - 1;
                unfolded.set(last, unfolded.get(last) + line.substring(1));
            } else {
                unfolded.add(line);
            }
        }

        int imported = 0;
        Card cur = null;
        for (String l : unfolded) {
            String t = l.trim();
            String up = t.toUpperCase(Locale.US);
            if (up.equals("BEGIN:VCARD")) {
                cur = new Card();
            } else if (up.equals("END:VCARD")) {
                if (cur != null && insertCard(c.getContentResolver(), cur)) imported++;
                cur = null;
            } else if (cur != null) {
                int colon = t.indexOf(':');
                if (colon <= 0) continue;
                String prop = t.substring(0, colon).toUpperCase(Locale.US);
                String val = t.substring(colon + 1);
                String base = prop;
                int semi = prop.indexOf(';');
                if (semi > 0) base = prop.substring(0, semi);

                if (base.equals("FN")) {
                    cur.fn = unesc(val);
                } else if (base.equals("N")) {
                    String[] p = val.split(";", -1);
                    if (p.length > 0) cur.family = unesc(p[0]);
                    if (p.length > 1) cur.given = unesc(p[1]);
                    if (p.length > 2) cur.middle = unesc(p[2]);
                    if (p.length > 3) cur.prefix = unesc(p[3]);
                    if (p.length > 4) cur.suffix = unesc(p[4]);
                } else if (base.equals("TEL")) {
                    String num = val.trim();
                    if (num.length() > 0) cur.phones.add(new String[] { num, prop });
                } else if (base.equals("EMAIL")) {
                    String em = val.trim();
                    if (em.length() > 0) cur.emails.add(new String[] { em, prop });
                } else if (base.equals("ORG")) {
                    int s = val.indexOf(';');
                    cur.org = unesc(s >= 0 ? val.substring(0, s) : val);
                } else if (base.equals("TITLE")) {
                    cur.title = unesc(val);
                } else if (base.equals("ADR")) {
                    String[] parts = val.split(";");
                    StringBuilder ab = new StringBuilder();
                    for (String ap : parts) {
                        String u = unesc(ap).trim();
                        if (u.length() > 0) {
                            if (ab.length() > 0) ab.append(", ");
                            ab.append(u);
                        }
                    }
                    cur.adr = ab.toString();
                } else if (base.equals("BDAY")) {
                    cur.bday = val.trim();
                } else if (base.equals("NOTE")) {
                    cur.note = unesc(val);
                }
            }
        }
        return imported;
    }

    private static boolean insertCard(ContentResolver cr, Card c) {
        if (c.fn.length() == 0 && c.given.length() == 0 && c.family.length() == 0 && c.phones.isEmpty() && c.emails.isEmpty()) {
            return false;
        }
        ArrayList<ContentProviderOperation> ops = new ArrayList<ContentProviderOperation>();
        ops.add(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, null)
                .withValue(RawContacts.ACCOUNT_NAME, null)
                .build());
        String given = c.given, family = c.family;
        if (given.length() == 0 && family.length() == 0 && c.fn.length() > 0) {
            String[] p = c.fn.trim().split("\\s+", 2);
            given = p[0];
            if (p.length > 1) family = p[1];
        }
        if (given.length() > 0 || family.length() > 0 || c.prefix.length() > 0 || c.middle.length() > 0 || c.suffix.length() > 0) {
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(StructuredName.GIVEN_NAME, given)
                    .withValue(StructuredName.FAMILY_NAME, family)
                    .withValue(StructuredName.MIDDLE_NAME, c.middle)
                    .withValue(StructuredName.PREFIX, c.prefix)
                    .withValue(StructuredName.SUFFIX, c.suffix)
                    .build());
        }
        if (c.org.length() > 0 || c.title.length() > 0) {
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, Organization.CONTENT_ITEM_TYPE)
                    .withValue(Organization.COMPANY, c.org)
                    .withValue(Organization.TITLE, c.title)
                    .withValue(Organization.TYPE, Organization.TYPE_WORK)
                    .build());
        }
        for (String[] p : c.phones) {
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                    .withValue(Phone.NUMBER, p[0])
                    .withValue(Phone.TYPE, parsePhoneType(p[1]))
                    .build());
        }
        for (String[] e : c.emails) {
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, Email.CONTENT_ITEM_TYPE)
                    .withValue(Email.ADDRESS, e[0])
                    .withValue(Email.TYPE, parseEmailType(e[1]))
                    .build());
        }
        if (c.adr.length() > 0) {
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, StructuredPostal.CONTENT_ITEM_TYPE)
                    .withValue(StructuredPostal.FORMATTED_ADDRESS, c.adr)
                    .withValue(StructuredPostal.TYPE, StructuredPostal.TYPE_HOME)
                    .build());
        }
        if (c.bday.length() > 0) {
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, Event.CONTENT_ITEM_TYPE)
                    .withValue(Event.START_DATE, c.bday)
                    .withValue(Event.TYPE, Event.TYPE_BIRTHDAY)
                    .build());
        }
        if (c.note.length() > 0) {
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, Note.CONTENT_ITEM_TYPE)
                    .withValue(Note.NOTE, c.note)
                    .build());
        }
        try {
            cr.applyBatch(ContactsContract.AUTHORITY, ops);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String phoneTypeToken(int t) {
        if (t == Phone.TYPE_HOME) return "HOME";
        if (t == Phone.TYPE_WORK) return "WORK";
        if (t == Phone.TYPE_MAIN) return "MAIN";
        if (t == Phone.TYPE_OTHER) return "OTHER";
        return "CELL";
    }

    private static int parsePhoneType(String prop) {
        if (prop.contains("HOME")) return Phone.TYPE_HOME;
        if (prop.contains("WORK")) return Phone.TYPE_WORK;
        if (prop.contains("MAIN")) return Phone.TYPE_MAIN;
        if (prop.contains("OTHER")) return Phone.TYPE_OTHER;
        return Phone.TYPE_MOBILE;
    }

    private static String emailTypeToken(int t) {
        if (t == Email.TYPE_WORK) return "WORK";
        if (t == Email.TYPE_OTHER) return "OTHER";
        return "HOME";
    }

    private static int parseEmailType(String prop) {
        if (prop.contains("WORK")) return Email.TYPE_WORK;
        if (prop.contains("OTHER")) return Email.TYPE_OTHER;
        return Email.TYPE_HOME;
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\r\n", "\\n").replace("\n", "\\n")
                .replace(";", "\\;").replace(",", "\\,");
    }

    private static String unesc(String s) {
        if (s == null) return "";
        return s.replace("\\n", "\n").replace("\\N", "\n")
                .replace("\\;", ";").replace("\\,", ",").replace("\\\\", "\\");
    }

    private static String safe(String s) { return s != null ? s.trim() : ""; }
}
