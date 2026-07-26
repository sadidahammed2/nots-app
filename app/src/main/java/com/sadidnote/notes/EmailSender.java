package com.sadidnote.notes;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import android.widget.Toast;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.api.client.extensions.android.http.AndroidHttp;
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.Message;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.Properties;

import javax.mail.MessagingException;
import javax.mail.Session;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;

public class EmailSender {

    public static void sendGmail(Context context, final String recipientEmail, final String subject, final String bodyText) {
        GoogleSignInAccount account = GoogleSignIn.getLastSignedInAccount(context);
        if (account == null) {
            showToast(context, "Please sign in with Google in Media Vault first!");
            return;
        }

        new Thread(() -> {
            try {
                GoogleAccountCredential credential = GoogleAccountCredential.usingOAuth2(
                        context, Collections.singleton("https://www.googleapis.com/auth/gmail.send"));
                credential.setSelectedAccount(account.getAccount());

                Gmail service = new Gmail.Builder(
                        AndroidHttp.newCompatibleTransport(),
                        new GsonFactory(),
                        credential)
                        .setApplicationName("Notes App")
                        .build();

                MimeMessage email = createEmail(recipientEmail, account.getEmail(), subject, bodyText);
                Message message = createMessageWithEmail(email);

                service.users().messages().send("me", message).execute();
                showToast(context, "SOS Email Sent Successfully!");

            } catch (Exception e) {
                Log.e("EmailSender", "Detailed Error: ", e);
                String errorMsg = e.getMessage();
                if (errorMsg != null && errorMsg.contains("403")) {
                    showToast(context, "Error 403: Enable Gmail API in Cloud Console & add Test User.");
                } else if (errorMsg != null && errorMsg.contains("Insufficient Permission")) {
                    showToast(context, "Error: Insufficient Permission. Please Re-login.");
                } else {
                    showToast(context, "Email Failed: " + errorMsg);
                }
            }
        }).start();
    }

    private static void showToast(Context context, String msg) {
        new Handler(Looper.getMainLooper()).post(() -> 
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show());
    }

    private static MimeMessage createEmail(String to, String from, String subject, String bodyText) throws MessagingException {
        Properties props = new Properties();
        Session session = Session.getDefaultInstance(props, null);
        MimeMessage email = new MimeMessage(session);
        email.setFrom(new InternetAddress(from));
        email.addRecipient(javax.mail.Message.RecipientType.TO, new InternetAddress(to));
        email.setSubject(subject);
        email.setText(bodyText);
        return email;
    }

    private static Message createMessageWithEmail(MimeMessage emailContent) throws MessagingException, IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        emailContent.writeTo(buffer);
        byte[] bytes = buffer.toByteArray();
        String encodedEmail = Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_WRAP);
        Message message = new Message();
        message.setRaw(encodedEmail);
        return message;
    }
}
