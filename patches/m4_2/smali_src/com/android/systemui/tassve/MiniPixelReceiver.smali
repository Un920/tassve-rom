.class public Lcom/android/systemui/tassve/MiniPixelReceiver;
.super Landroid/content/BroadcastReceiver;

.method public constructor <init>()V
    .registers 1
    invoke-direct {p0}, Landroid/content/BroadcastReceiver;-><init>()V
    return-void
.end method

.method public onReceive(Landroid/content/Context;Landroid/content/Intent;)V
    .registers 4
    invoke-static {p2}, Lcom/android/systemui/tassve/MiniPixelController;->onBroadcast(Landroid/content/Intent;)V
    return-void
.end method
