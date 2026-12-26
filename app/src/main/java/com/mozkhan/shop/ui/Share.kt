package com.mozkhan.shop.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Hands a text to whatever messenger the user picks. */
fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, "ارسال با")) }
        .onFailure { Toast.makeText(context, "برنامه‌ای برای ارسال پیدا نشد", Toast.LENGTH_LONG).show() }
}

/** Opens the SMS app with the message filled in; nothing is sent until the user presses send there. */
fun openSms(context: Context, phone: String, text: String) {
    val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phone))).putExtra("sms_body", text)
    runCatching { context.startActivity(sms) }.onFailure { shareText(context, text) }
}
