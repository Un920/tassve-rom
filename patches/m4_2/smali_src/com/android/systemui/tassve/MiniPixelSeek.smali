.class public Lcom/android/systemui/tassve/MiniPixelSeek;
.super Ljava/lang/Object;
.implements Landroid/widget/SeekBar$OnSeekBarChangeListener;

.method public constructor <init>()V
    .registers 1
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V
    return-void
.end method

.method public onProgressChanged(Landroid/widget/SeekBar;IZ)V
    .registers 4
    if-eqz p3, :cond_done
    invoke-static {p2}, Lcom/android/systemui/tassve/MiniPixelController;->setBrightness(I)V
    :cond_done
    return-void
.end method

.method public onStartTrackingTouch(Landroid/widget/SeekBar;)V
    .registers 2
    return-void
.end method

.method public onStopTrackingTouch(Landroid/widget/SeekBar;)V
    .registers 2
    return-void
.end method
