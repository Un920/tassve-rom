#!/usr/bin/env python3
"""
Surgical 1-line smali hooks connecting Dialer.apk's real KitKat telephony
fragments (InCallActivity, AnswerFragment, CallCardFragment, CallButtonFragment)
to com.tassve.incall.TassveInCallUI.
"""
import os
import re
import sys

SMALI_ROOT = sys.argv[1]
INC = os.path.join(SMALI_ROOT, "com", "android", "incallui")


def patch_file(name, fn):
    p = os.path.join(INC, name)
    txt = open(p, "r", encoding="utf-8").read()
    new_txt = fn(txt)
    if new_txt != txt:
        open(p, "w", encoding="utf-8", newline="\n").write(new_txt)
        print(f"PATCHED {name}")
    else:
        print(f"UNCHANGED {name}")


def insert_after_method_prologue(txt, sig, snippet, marker=None):
    pat = re.compile(rf'(\.method [^\n]*{re.escape(sig)}\n[\s\S]*?)(\n\.end method)')
    m = pat.search(txt)
    assert m, f"Method not found: {sig}"
    body = m.group(1)
    if snippet.strip() in body:
        return txt
    if marker:
        assert marker in body, f"Marker not found in {sig}: {marker}"
        body = body.replace(marker, marker + "\n" + snippet, 1)
    else:
        # Insert after .prologue (or after .locals/.registers line)
        pm = re.search(r'^\s*\.prologue\s*$', body, re.M)
        if pm:
            idx = pm.end()
            body = body[:idx] + "\n" + snippet + body[idx:]
        else:
            rm = re.search(r'^\s*\.(?:registers|locals)\s+\d+\s*$', body, re.M)
            assert rm, f"No prologue/registers in {sig}"
            idx = rm.end()
            body = body[:idx] + "\n" + snippet + body[idx:]
    return txt[:m.start()] + body + m.group(2) + txt[m.end():]


def insert_before_returns(txt, sig, snippet):
    pat = re.compile(rf'(\.method [^\n]*{re.escape(sig)}\n)([\s\S]*?)(\n\.end method)')
    m = pat.search(txt)
    assert m, f"Method not found: {sig}"
    body = m.group(2)
    if snippet.strip() in body:
        return txt
    body = re.sub(r'^([ \t]*return-void\s*)$', snippet + "\n\\1", body, flags=re.M)
    return txt[:m.start()] + m.group(1) + body + m.group(3) + txt[m.end():]


# 1. InCallActivity: attach/onResume/onPause/onDestroy
def patch_incall_activity(txt):
    txt = insert_after_method_prologue(
        txt, "onCreate(Landroid/os/Bundle;)V",
        "    invoke-static {p0}, Lcom/tassve/incall/TassveInCallUI;->attach(Landroid/app/Activity;)V",
        marker="invoke-direct {p0}, Lcom/android/incallui/InCallActivity;->initializeInCall()V",
    )
    txt = insert_before_returns(
        txt, "onResume()V",
        "    invoke-static {p0}, Lcom/tassve/incall/TassveInCallUI;->onResume(Landroid/app/Activity;)V",
    )
    txt = insert_before_returns(
        txt, "onPause()V",
        "    invoke-static {p0}, Lcom/tassve/incall/TassveInCallUI;->onPause(Landroid/app/Activity;)V",
    )
    txt = insert_after_method_prologue(
        txt, "onDestroy()V",
        "    invoke-static {p0}, Lcom/tassve/incall/TassveInCallUI;->onDestroy(Landroid/app/Activity;)V",
    )
    txt = insert_after_method_prologue(
        txt, "onKeyDown(ILandroid/view/KeyEvent;)Z",
        "    invoke-static {p0, p1}, Lcom/tassve/incall/TassveInCallUI;->onKeyDown(Landroid/app/Activity;I)Z\n"
        "    move-result v0\n"
        "    if-eqz v0, :tassve_key_cont\n"
        "    const/4 v0, 0x1\n"
        "    return v0\n"
        "    :tassve_key_cont",
    )
    return txt


# 2. AnswerFragment: showAnswerUi(Z)V
def patch_answer(txt):
    txt = insert_after_method_prologue(
        txt, "showAnswerUi(Z)V",
        "    invoke-static {p0, p1}, Lcom/tassve/incall/TassveInCallUI;->onIncomingChanged(Lcom/android/incallui/AnswerFragment;Z)V",
    )
    return txt


# 3. CallCardFragment: name/number/image/elapsed/callState
def patch_callcard(txt):
    txt = insert_after_method_prologue(
        txt, "setPrimaryName(Ljava/lang/String;Z)V",
        "    invoke-static {p1}, Lcom/tassve/incall/TassveInCallUI;->onPrimaryName(Ljava/lang/String;)V",
    )
    txt = insert_after_method_prologue(
        txt, "setPrimaryPhoneNumber(Ljava/lang/String;)V",
        "    invoke-static {p1}, Lcom/tassve/incall/TassveInCallUI;->onPrimaryNumber(Ljava/lang/String;)V",
    )
    txt = insert_after_method_prologue(
        txt, "setPrimaryImage(Landroid/graphics/drawable/Drawable;)V",
        "    invoke-static {p1}, Lcom/tassve/incall/TassveInCallUI;->onPrimaryImage(Landroid/graphics/drawable/Drawable;)V",
    )
    txt = insert_after_method_prologue(
        txt, "setPrimaryCallElapsedTime(ZLjava/lang/String;)V",
        "    invoke-static {p1, p2}, Lcom/tassve/incall/TassveInCallUI;->onElapsedTime(ZLjava/lang/String;)V",
    )
    # Call status text: read mCallStateLabel.getText() right before returning from setCallState
    cs_snip = (
        "    iget-object v0, p0, Lcom/android/incallui/CallCardFragment;->mCallStateLabel:Landroid/widget/TextView;\n"
        "    if-eqz v0, :tassve_skip_cs\n"
        "    invoke-virtual {v0}, Landroid/widget/TextView;->getText()Ljava/lang/CharSequence;\n"
        "    move-result-object v0\n"
        "    invoke-static {v0}, Lcom/tassve/incall/TassveInCallUI;->onCallStateText(Ljava/lang/CharSequence;)V\n"
        "    :tassve_skip_cs"
    )
    txt = insert_before_returns(
        txt,
        "setCallState(ILcom/android/services/telephony/common/Call$DisconnectCause;ZLjava/lang/String;Ljava/lang/String;)V",
        cs_snip,
    )
    return txt


# 4. CallButtonFragment: setMute/setHold/setAudio/displayDialpad
def patch_callbutton(txt):
    txt = insert_after_method_prologue(
        txt, "setMute(Z)V",
        "    invoke-static {p1}, Lcom/tassve/incall/TassveInCallUI;->onMuteChanged(Z)V",
    )
    txt = insert_after_method_prologue(
        txt, "setHold(Z)V",
        "    invoke-static {p1}, Lcom/tassve/incall/TassveInCallUI;->onHoldChanged(Z)V",
    )
    txt = insert_after_method_prologue(
        txt, "setAudio(I)V",
        "    invoke-static {p1}, Lcom/tassve/incall/TassveInCallUI;->onAudioChanged(I)V",
    )
    txt = insert_after_method_prologue(
        txt, "displayDialpad(Z)V",
        "    invoke-static {p1}, Lcom/tassve/incall/TassveInCallUI;->onDialpadVisible(Z)V",
    )
    return txt


# 5. StatusBarNotifier: defer fullScreenIntent while unlocked so SystemUI shows Pixel heads-up popup
def patch_statusbar_notifier(txt):
    marker = "    invoke-virtual {p1, p2, v1}, Landroid/app/Notification$Builder;->setFullScreenIntent(Landroid/app/PendingIntent;Z)Landroid/app/Notification$Builder;"
    if "TassvePopupBridge;->handleFullScreenIntent" in txt:
        return txt
    assert marker in txt, "setFullScreenIntent marker missing"
    hook = (
        "    iget-object v2, p0, Lcom/android/incallui/StatusBarNotifier;->mContext:Landroid/content/Context;\n"
        "    invoke-static {v2, p3}, Lcom/tassve/incall/TassvePopupBridge;->handleFullScreenIntent(Landroid/content/Context;Lcom/android/services/telephony/common/Call;)Z\n"
        "    move-result v2\n"
        "    if-nez v2, :tassve_skip_fsi\n"
        + marker + "\n"
        "    :tassve_skip_fsi"
    )
    return txt.replace(marker, hook, 1)


def main():
    patch_file("InCallActivity.smali", patch_incall_activity)
    patch_file("AnswerFragment.smali", patch_answer)
    patch_file("CallCardFragment.smali", patch_callcard)
    patch_file("CallButtonFragment.smali", patch_callbutton)
    patch_file("StatusBarNotifier.smali", patch_statusbar_notifier)
    print("INCALL_SMALI_PATCH_OK")


if __name__ == "__main__":
    main()
