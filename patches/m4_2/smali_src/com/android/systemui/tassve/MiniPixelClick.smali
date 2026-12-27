.class public Lcom/android/systemui/tassve/MiniPixelClick;
.super Ljava/lang/Object;
.implements Landroid/view/View$OnClickListener;

.field private final mTag:I

.method public constructor <init>(I)V
    .registers 2
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V
    iput p1, p0, Lcom/android/systemui/tassve/MiniPixelClick;->mTag:I
    return-void
.end method

.method public onClick(Landroid/view/View;)V
    .registers 3
    iget v0, p0, Lcom/android/systemui/tassve/MiniPixelClick;->mTag:I
    invoke-static {p1, v0}, Lcom/android/systemui/tassve/MiniPixelController;->onAction(Landroid/view/View;I)V
    return-void
.end method
