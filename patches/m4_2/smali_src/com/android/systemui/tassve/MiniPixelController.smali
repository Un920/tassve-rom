.class public Lcom/android/systemui/tassve/MiniPixelController;
.super Ljava/lang/Object;

# Static state (single SystemUI process)
.field private static sBar:Lcom/android/systemui/statusbar/phone/PhoneStatusBar;
.field private static sCtx:Landroid/content/Context;
.field private static sDensity:F
.field private static sExpanded:Z
.field private static sAccentColor:I
.field private static sAccentOnColor:I
.field private static sBatteryPct:I
.field private static sBatteryCharging:Z

# Dynamic views
.field private static sBrightRow:Landroid/view/View;
.field private static sBrightSeek:Landroid/widget/SeekBar;
.field private static sBrightIcon:Landroid/widget/ImageView;
.field private static sRow2:Landroid/view/View;
.field private static sRow3:Landroid/view/View;
.field private static sHandleBar:Landroid/view/View;
.field private static sClearPill:Landroid/widget/TextView;

# 8 wide Pixel QS pills
.field private static sPills:[Landroid/view/View;
.field private static sIcons:[Landroid/widget/ImageView;
.field private static sTitles:[Landroid/widget/TextView;
.field private static sSubs:[Landroid/widget/TextView;
.field private static sActive:[Z

# ─── Helpers ───────────────────────────────────────────────────────────────

.method private static dp(F)I
    .registers 2
    sget v0, Lcom/android/systemui/tassve/MiniPixelController;->sDensity:F
    mul-float/2addr v0, p0
    const/high16 p0, 0x3f000000    # 0.5f
    add-float/2addr v0, p0
    float-to-int v0, v0
    return v0
.end method

.method private static resId(Ljava/lang/String;Ljava/lang/String;)I
    .registers 5
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;
    invoke-virtual {v0}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;
    move-result-object v1
    const-string v2, "com.android.systemui"
    invoke-virtual {v1, p0, p1, v2}, Landroid/content/res/Resources;->getIdentifier(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)I
    move-result v0
    return v0
.end method

.method private static loadColorKey(Ljava/lang/String;I)I
    .registers 5
    :try_start
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;
    invoke-virtual {v0}, Landroid/content/Context;->getContentResolver()Landroid/content/ContentResolver;
    move-result-object v0
    invoke-static {v0, p0}, Landroid/provider/Settings$System;->getString(Landroid/content/ContentResolver;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v1
    if-eqz v1, :cond_ret
    invoke-virtual {v1}, Ljava/lang/String;->trim()Ljava/lang/String;
    move-result-object v1
    invoke-virtual {v1}, Ljava/lang/String;->length()I
    move-result v2
    if-lez v2, :cond_ret
    invoke-static {v1}, Landroid/graphics/Color;->parseColor(Ljava/lang/String;)I
    move-result p1
    :try_end
    .catch Ljava/lang/Throwable; {:try_start .. :try_end} :catch_err
    :cond_ret
    return p1
    :catch_err
    move-exception v0
    return p1
.end method

.method private static makeRoundBg(IFII)Landroid/graphics/drawable/GradientDrawable;
    .registers 6
    new-instance v0, Landroid/graphics/drawable/GradientDrawable;
    invoke-direct {v0}, Landroid/graphics/drawable/GradientDrawable;-><init>()V
    invoke-virtual {v0, p0}, Landroid/graphics/drawable/GradientDrawable;->setColor(I)V
    invoke-static {p1}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v1
    int-to-float v1, v1
    invoke-virtual {v0, v1}, Landroid/graphics/drawable/GradientDrawable;->setCornerRadius(F)V
    if-lez p2, :cond_done
    invoke-virtual {v0, p2, p3}, Landroid/graphics/drawable/GradientDrawable;->setStroke(II)V
    :cond_done
    return-object v0
.end method

.method private static collapseShade()V
    .registers 1
    :try_start
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sBar:Lcom/android/systemui/statusbar/phone/PhoneStatusBar;
    if-eqz v0, :cond_ret
    invoke-virtual {v0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->animateCollapsePanels()V
    :try_end
    .catch Ljava/lang/Throwable; {:try_start .. :try_end} :catch_err
    :cond_ret
    return-void
    :catch_err
    move-exception v0
    return-void
.end method

.method private static launchSettings(Ljava/lang/String;)V
    .registers 3
    :try_start
    new-instance v0, Landroid/content/Intent;
    invoke-direct {v0, p0}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V
    const/high16 v1, 0x10000000
    invoke-virtual {v0, v1}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;
    sget-object v1, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;
    invoke-virtual {v1, v0}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->collapseShade()V
    :try_end
    .catch Ljava/lang/Throwable; {:try_start .. :try_end} :catch_err
    return-void
    :catch_err
    move-exception v0
    return-void
.end method

.method private static bounce(Landroid/view/View;)V
    .registers 10
    if-nez p0, :cond_go
    return-void
    :cond_go
    new-instance v0, Landroid/view/animation/ScaleAnimation;
    const/high16 v1, 0x3f800000    # 1.0f
    const v2, 0x3f70a3d7    # 0.94f
    const/high16 v3, 0x3f800000    # 1.0f
    const v4, 0x3f70a3d7    # 0.94f
    const/4 v5, 0x1
    const/high16 v6, 0x3f000000    # 0.5f
    const/4 v7, 0x1
    const/high16 v8, 0x3f000000    # 0.5f
    invoke-direct/range {v0 .. v8}, Landroid/view/animation/ScaleAnimation;-><init>(FFFFIFIF)V
    const-wide/16 v1, 0x6e    # 110ms
    invoke-virtual {v0, v1, v2}, Landroid/view/animation/ScaleAnimation;->setDuration(J)V
    const/4 v1, 0x2    # REVERSE
    invoke-virtual {v0, v1}, Landroid/view/animation/ScaleAnimation;->setRepeatMode(I)V
    const/4 v1, 0x1
    invoke-virtual {v0, v1}, Landroid/view/animation/ScaleAnimation;->setRepeatCount(I)V
    new-instance v1, Landroid/view/animation/DecelerateInterpolator;
    invoke-direct {v1}, Landroid/view/animation/DecelerateInterpolator;-><init>()V
    invoke-virtual {v0, v1}, Landroid/view/animation/ScaleAnimation;->setInterpolator(Landroid/view/animation/Interpolator;)V
    invoke-virtual {p0, v0}, Landroid/view/View;->startAnimation(Landroid/view/animation/Animation;)V
    return-void
.end method

.method private static animateIn(Landroid/view/View;)V
    .registers 4
    if-nez p0, :cond_go
    return-void
    :cond_go
    const/4 v0, 0x0
    invoke-virtual {p0, v0}, Landroid/view/View;->setVisibility(I)V
    const/4 v0, 0x0
    invoke-virtual {p0, v0}, Landroid/view/View;->setAlpha(F)V
    const/high16 v0, -0x3ee00000    # -10.0f
    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v0
    int-to-float v0, v0
    invoke-virtual {p0, v0}, Landroid/view/View;->setTranslationY(F)V
    invoke-virtual {p0}, Landroid/view/View;->animate()Landroid/view/ViewPropertyAnimator;
    move-result-object v0
    const/high16 v1, 0x3f800000    # 1.0f
    invoke-virtual {v0, v1}, Landroid/view/ViewPropertyAnimator;->alpha(F)Landroid/view/ViewPropertyAnimator;
    move-result-object v0
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Landroid/view/ViewPropertyAnimator;->translationY(F)Landroid/view/ViewPropertyAnimator;
    move-result-object v0
    const-wide/16 v1, 0xc8    # 200ms
    invoke-virtual {v0, v1, v2}, Landroid/view/ViewPropertyAnimator;->setDuration(J)Landroid/view/ViewPropertyAnimator;
    move-result-object v0
    invoke-virtual {v0}, Landroid/view/ViewPropertyAnimator;->start()V
    return-void
.end method

# ─── Pill builder ──────────────────────────────────────────────────────────

.method private static buildPill(ILjava/lang/String;Ljava/lang/String;)Landroid/widget/LinearLayout;
    .registers 12
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;

    new-instance v1, Landroid/widget/LinearLayout;
    invoke-direct {v1, v0}, Landroid/widget/LinearLayout;-><init>(Landroid/content/Context;)V
    const/4 v2, 0x0    # HORIZONTAL
    invoke-virtual {v1, v2}, Landroid/widget/LinearLayout;->setOrientation(I)V
    const/16 v2, 0x10    # CENTER_VERTICAL
    invoke-virtual {v1, v2}, Landroid/widget/LinearLayout;->setGravity(I)V
    const/high16 v2, 0x41200000    # 10dp
    invoke-static {v2}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v3
    const/high16 v2, 0x41000000    # 8dp
    invoke-static {v2}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v4
    const/4 v5, 0x0
    invoke-virtual {v1, v3, v5, v4, v5}, Landroid/widget/LinearLayout;->setPadding(IIII)V
    const/4 v2, 0x1
    invoke-virtual {v1, v2}, Landroid/widget/LinearLayout;->setClickable(Z)V
    invoke-virtual {v1, v2}, Landroid/widget/LinearLayout;->setFocusable(Z)V
    new-instance v2, Lcom/android/systemui/tassve/MiniPixelClick;
    invoke-direct {v2, p0}, Lcom/android/systemui/tassve/MiniPixelClick;-><init>(I)V
    invoke-virtual {v1, v2}, Landroid/widget/LinearLayout;->setOnClickListener(Landroid/view/View$OnClickListener;)V

    # Icon
    new-instance v2, Landroid/widget/ImageView;
    invoke-direct {v2, v0}, Landroid/widget/ImageView;-><init>(Landroid/content/Context;)V
    sget-object v3, Landroid/widget/ImageView$ScaleType;->CENTER_INSIDE:Landroid/widget/ImageView$ScaleType;
    invoke-virtual {v2, v3}, Landroid/widget/ImageView;->setScaleType(Landroid/widget/ImageView$ScaleType;)V
    new-instance v3, Landroid/widget/LinearLayout$LayoutParams;
    const/high16 v4, 0x41a00000    # 20dp
    invoke-static {v4}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v4
    invoke-direct {v3, v4, v4}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    const/high16 v4, 0x41000000    # 8dp right margin
    invoke-static {v4}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v4
    iput v4, v3, Landroid/widget/LinearLayout$LayoutParams;->rightMargin:I
    invoke-virtual {v1, v2, v3}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    # Text column
    new-instance v3, Landroid/widget/LinearLayout;
    invoke-direct {v3, v0}, Landroid/widget/LinearLayout;-><init>(Landroid/content/Context;)V
    const/4 v4, 0x1    # VERTICAL
    invoke-virtual {v3, v4}, Landroid/widget/LinearLayout;->setOrientation(I)V

    # Title
    new-instance v4, Landroid/widget/TextView;
    invoke-direct {v4, v0}, Landroid/widget/TextView;-><init>(Landroid/content/Context;)V
    invoke-virtual {v4, p1}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    const/4 v5, 0x1    # COMPLEX_UNIT_DIP
    const/high16 v6, 0x41400000    # 12dp
    invoke-virtual {v4, v5, v6}, Landroid/widget/TextView;->setTextSize(IF)V
    const/4 v5, 0x1
    invoke-virtual {v4, v5}, Landroid/widget/TextView;->setSingleLine(Z)V
    sget-object v5, Landroid/text/TextUtils$TruncateAt;->END:Landroid/text/TextUtils$TruncateAt;
    invoke-virtual {v4, v5}, Landroid/widget/TextView;->setEllipsize(Landroid/text/TextUtils$TruncateAt;)V
    sget-object v5, Landroid/graphics/Typeface;->DEFAULT_BOLD:Landroid/graphics/Typeface;
    invoke-virtual {v4, v5}, Landroid/widget/TextView;->setTypeface(Landroid/graphics/Typeface;)V
    const/4 v5, 0x0
    invoke-virtual {v4, v5}, Landroid/widget/TextView;->setIncludeFontPadding(Z)V
    invoke-virtual {v3, v4}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;)V

    # Subtext
    new-instance v5, Landroid/widget/TextView;
    invoke-direct {v5, v0}, Landroid/widget/TextView;-><init>(Landroid/content/Context;)V
    invoke-virtual {v5, p2}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    const/4 v6, 0x1    # COMPLEX_UNIT_DIP
    const/high16 v7, 0x41200000    # 10dp
    invoke-virtual {v5, v6, v7}, Landroid/widget/TextView;->setTextSize(IF)V
    const/4 v6, 0x1
    invoke-virtual {v5, v6}, Landroid/widget/TextView;->setSingleLine(Z)V
    sget-object v6, Landroid/text/TextUtils$TruncateAt;->END:Landroid/text/TextUtils$TruncateAt;
    invoke-virtual {v5, v6}, Landroid/widget/TextView;->setEllipsize(Landroid/text/TextUtils$TruncateAt;)V
    const/4 v6, 0x0
    invoke-virtual {v5, v6}, Landroid/widget/TextView;->setIncludeFontPadding(Z)V
    invoke-virtual {v3, v5}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;)V

    new-instance v6, Landroid/widget/LinearLayout$LayoutParams;
    const/4 v7, -0x1
    const/4 v8, -0x2
    invoke-direct {v6, v7, v8}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    invoke-virtual {v1, v3, v6}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    # Store refs
    sget-object v6, Lcom/android/systemui/tassve/MiniPixelController;->sPills:[Landroid/view/View;
    aput-object v1, v6, p0
    sget-object v6, Lcom/android/systemui/tassve/MiniPixelController;->sIcons:[Landroid/widget/ImageView;
    aput-object v2, v6, p0
    sget-object v6, Lcom/android/systemui/tassve/MiniPixelController;->sTitles:[Landroid/widget/TextView;
    aput-object v4, v6, p0
    sget-object v6, Lcom/android/systemui/tassve/MiniPixelController;->sSubs:[Landroid/widget/TextView;
    aput-object v5, v6, p0

    return-object v1
.end method

.method private static buildRow(ILjava/lang/String;Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;)Landroid/widget/LinearLayout;
    .registers 12
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;
    new-instance v1, Landroid/widget/LinearLayout;
    invoke-direct {v1, v0}, Landroid/widget/LinearLayout;-><init>(Landroid/content/Context;)V
    const/4 v2, 0x0
    invoke-virtual {v1, v2}, Landroid/widget/LinearLayout;->setOrientation(I)V

    const/high16 v2, 0x42300000    # 44dp height
    invoke-static {v2}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v2
    const/high16 v3, 0x40c00000    # 6dp gap
    invoke-static {v3}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v3

    invoke-static {p0, p1, p2}, Lcom/android/systemui/tassve/MiniPixelController;->buildPill(ILjava/lang/String;Ljava/lang/String;)Landroid/widget/LinearLayout;
    move-result-object v4
    new-instance v5, Landroid/widget/LinearLayout$LayoutParams;
    const/4 p0, 0x0
    const/high16 p1, 0x3f800000    # 1.0f
    invoke-direct {v5, p0, v2, p1}, Landroid/widget/LinearLayout$LayoutParams;-><init>(IIF)V
    iput v3, v5, Landroid/widget/LinearLayout$LayoutParams;->rightMargin:I
    invoke-virtual {v1, v4, v5}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    invoke-static {p3, p4, p5}, Lcom/android/systemui/tassve/MiniPixelController;->buildPill(ILjava/lang/String;Ljava/lang/String;)Landroid/widget/LinearLayout;
    move-result-object v4
    new-instance v5, Landroid/widget/LinearLayout$LayoutParams;
    invoke-direct {v5, p0, v2, p1}, Landroid/widget/LinearLayout$LayoutParams;-><init>(IIF)V
    invoke-virtual {v1, v4, v5}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    return-object v1
.end method

.method private static buildFooterBtn(ILjava/lang/String;)Landroid/widget/ImageView;
    .registers 7
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;
    new-instance v1, Landroid/widget/ImageView;
    invoke-direct {v1, v0}, Landroid/widget/ImageView;-><init>(Landroid/content/Context;)V
    sget-object v2, Landroid/widget/ImageView$ScaleType;->CENTER_INSIDE:Landroid/widget/ImageView$ScaleType;
    invoke-virtual {v1, v2}, Landroid/widget/ImageView;->setScaleType(Landroid/widget/ImageView$ScaleType;)V
    const/high16 v2, 0x41000000    # 8dp padding
    invoke-static {v2}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v2
    invoke-virtual {v1, v2, v2, v2, v2}, Landroid/widget/ImageView;->setPadding(IIII)V
    const v2, -0xd4d6cd    # #FF2B2933
    const/high16 v3, 0x41900000    # 18dp radius (circle)
    const/4 v4, 0x0
    invoke-static {v2, v3, v4, v4}, Lcom/android/systemui/tassve/MiniPixelController;->makeRoundBg(IFII)Landroid/graphics/drawable/GradientDrawable;
    move-result-object v2
    invoke-virtual {v1, v2}, Landroid/widget/ImageView;->setBackground(Landroid/graphics/drawable/Drawable;)V
    const-string v2, "drawable"
    invoke-static {p1, v2}, Lcom/android/systemui/tassve/MiniPixelController;->resId(Ljava/lang/String;Ljava/lang/String;)I
    move-result v2
    if-eqz v2, :cond_noic
    invoke-virtual {v1, v2}, Landroid/widget/ImageView;->setImageResource(I)V
    const v2, -0xb100c    # #FFF4EFF4
    invoke-virtual {v1, v2}, Landroid/widget/ImageView;->setColorFilter(I)V
    :cond_noic
    const/4 v2, 0x1
    invoke-virtual {v1, v2}, Landroid/widget/ImageView;->setClickable(Z)V
    new-instance v2, Lcom/android/systemui/tassve/MiniPixelClick;
    invoke-direct {v2, p0}, Lcom/android/systemui/tassve/MiniPixelClick;-><init>(I)V
    invoke-virtual {v1, v2}, Landroid/widget/ImageView;->setOnClickListener(Landroid/view/View$OnClickListener;)V
    return-object v1
.end method

# ─── Attach (called once from PhoneStatusBar.makeStatusBarView) ───────────

.method public static attach(Lcom/android/systemui/statusbar/phone/PhoneStatusBar;)V
    .registers 13
    sput-object p0, Lcom/android/systemui/tassve/MiniPixelController;->sBar:Lcom/android/systemui/statusbar/phone/PhoneStatusBar;
    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mNotificationPanel:Lcom/android/systemui/statusbar/phone/NotificationPanelView;
    if-nez v0, :cond_ok
    return-void
    :cond_ok
    invoke-virtual {v0}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v1
    sput-object v1, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;
    invoke-virtual {v1}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;
    move-result-object v2
    invoke-virtual {v2}, Landroid/content/res/Resources;->getDisplayMetrics()Landroid/util/DisplayMetrics;
    move-result-object v2
    iget v2, v2, Landroid/util/DisplayMetrics;->density:F
    sput v2, Lcom/android/systemui/tassve/MiniPixelController;->sDensity:F

    const/4 v2, 0x0
    sput-boolean v2, Lcom/android/systemui/tassve/MiniPixelController;->sExpanded:Z
    const v2, -0x2f4301    # #FFD0BCFF default
    sput v2, Lcom/android/systemui/tassve/MiniPixelController;->sAccentColor:I
    const v2, -0xc7e18e    # #FF381E72 default
    sput v2, Lcom/android/systemui/tassve/MiniPixelController;->sAccentOnColor:I
    const/16 v2, 0x32    # 50%
    sput v2, Lcom/android/systemui/tassve/MiniPixelController;->sBatteryPct:I
    const/4 v2, 0x0
    sput-boolean v2, Lcom/android/systemui/tassve/MiniPixelController;->sBatteryCharging:Z

    const/16 v2, 0x8
    new-array v3, v2, [Landroid/view/View;
    sput-object v3, Lcom/android/systemui/tassve/MiniPixelController;->sPills:[Landroid/view/View;
    new-array v3, v2, [Landroid/widget/ImageView;
    sput-object v3, Lcom/android/systemui/tassve/MiniPixelController;->sIcons:[Landroid/widget/ImageView;
    new-array v3, v2, [Landroid/widget/TextView;
    sput-object v3, Lcom/android/systemui/tassve/MiniPixelController;->sTitles:[Landroid/widget/TextView;
    new-array v3, v2, [Landroid/widget/TextView;
    sput-object v3, Lcom/android/systemui/tassve/MiniPixelController;->sSubs:[Landroid/widget/TextView;
    new-array v3, v2, [Z
    sput-object v3, Lcom/android/systemui/tassve/MiniPixelController;->sActive:[Z

    # Find mp_qs_host & mp_footer_host
    const-string v2, "mp_qs_host"
    const-string v3, "id"
    invoke-static {v2, v3}, Lcom/android/systemui/tassve/MiniPixelController;->resId(Ljava/lang/String;Ljava/lang/String;)I
    move-result v2
    invoke-virtual {v0, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v2
    check-cast v2, Landroid/widget/LinearLayout;
    if-nez v2, :cond_has_host
    return-void
    :cond_has_host
    invoke-virtual {v2}, Landroid/widget/LinearLayout;->removeAllViews()V

    const/high16 v3, 0x41000000    # 8dp horiz padding
    invoke-static {v3}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v3
    const/high16 v4, 0x40800000    # 4dp top
    invoke-static {v4}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v4
    const/4 v5, 0x0
    invoke-virtual {v2, v3, v4, v3, v5}, Landroid/widget/LinearLayout;->setPadding(IIII)V

    # ── Brightness pill row (Stage 2) ──
    new-instance v3, Landroid/widget/LinearLayout;
    invoke-direct {v3, v1}, Landroid/widget/LinearLayout;-><init>(Landroid/content/Context;)V
    const/4 v4, 0x0
    invoke-virtual {v3, v4}, Landroid/widget/LinearLayout;->setOrientation(I)V
    const/16 v4, 0x10
    invoke-virtual {v3, v4}, Landroid/widget/LinearLayout;->setGravity(I)V
    const/high16 v4, 0x41200000    # 10dp
    invoke-static {v4}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v4
    const/4 v5, 0x0
    invoke-virtual {v3, v4, v5, v4, v5}, Landroid/widget/LinearLayout;->setPadding(IIII)V
    const v4, -0xd4d6cd    # #FF2B2933
    const/high16 v5, 0x41600000    # 14dp
    const/4 v6, 0x0
    invoke-static {v4, v5, v6, v6}, Lcom/android/systemui/tassve/MiniPixelController;->makeRoundBg(IFII)Landroid/graphics/drawable/GradientDrawable;
    move-result-object v4
    invoke-virtual {v3, v4}, Landroid/widget/LinearLayout;->setBackground(Landroid/graphics/drawable/Drawable;)V

    new-instance v4, Landroid/widget/ImageView;
    invoke-direct {v4, v1}, Landroid/widget/ImageView;-><init>(Landroid/content/Context;)V
    const-string v5, "mp_ic_sun"
    const-string v6, "drawable"
    invoke-static {v5, v6}, Lcom/android/systemui/tassve/MiniPixelController;->resId(Ljava/lang/String;Ljava/lang/String;)I
    move-result v5
    if-eqz v5, :cond_nosun
    invoke-virtual {v4, v5}, Landroid/widget/ImageView;->setImageResource(I)V
    :cond_nosun
    sput-object v4, Lcom/android/systemui/tassve/MiniPixelController;->sBrightIcon:Landroid/widget/ImageView;
    new-instance v5, Landroid/widget/LinearLayout$LayoutParams;
    const/high16 v6, 0x41900000    # 18dp
    invoke-static {v6}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v6
    invoke-direct {v5, v6, v6}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    const/high16 v6, 0x41000000    # 8dp
    invoke-static {v6}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v6
    iput v6, v5, Landroid/widget/LinearLayout$LayoutParams;->rightMargin:I
    invoke-virtual {v3, v4, v5}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    new-instance v4, Landroid/widget/SeekBar;
    invoke-direct {v4, v1}, Landroid/widget/SeekBar;-><init>(Landroid/content/Context;)V
    const/16 v5, 0xff
    invoke-virtual {v4, v5}, Landroid/widget/SeekBar;->setMax(I)V
    new-instance v5, Lcom/android/systemui/tassve/MiniPixelSeek;
    invoke-direct {v5}, Lcom/android/systemui/tassve/MiniPixelSeek;-><init>()V
    invoke-virtual {v4, v5}, Landroid/widget/SeekBar;->setOnSeekBarChangeListener(Landroid/widget/SeekBar$OnSeekBarChangeListener;)V
    sput-object v4, Lcom/android/systemui/tassve/MiniPixelController;->sBrightSeek:Landroid/widget/SeekBar;
    new-instance v5, Landroid/widget/LinearLayout$LayoutParams;
    const/4 v6, 0x0
    const/4 v7, -0x2
    const/high16 v8, 0x3f800000
    invoke-direct {v5, v6, v7, v8}, Landroid/widget/LinearLayout$LayoutParams;-><init>(IIF)V
    invoke-virtual {v3, v4, v5}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    sput-object v3, Lcom/android/systemui/tassve/MiniPixelController;->sBrightRow:Landroid/view/View;
    const/16 v4, 0x8    # GONE in Stage 1
    invoke-virtual {v3, v4}, Landroid/view/View;->setVisibility(I)V
    new-instance v4, Landroid/widget/LinearLayout$LayoutParams;
    const/4 v5, -0x1
    const/high16 v6, 0x41e00000    # 28dp tall thick Pixel brightness pill
    invoke-static {v6}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v6
    invoke-direct {v4, v5, v6}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    const/high16 v5, 0x40c00000    # 6dp bottom margin
    invoke-static {v5}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v5
    iput v5, v4, Landroid/widget/LinearLayout$LayoutParams;->bottomMargin:I
    invoke-virtual {v2, v3, v4}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    # ── 4 rows x 2 wide Pixel pills (gap = 6dp) ──
    const/high16 v3, 0x40c00000    # 6dp
    invoke-static {v3}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v9

    # Row 0 (Stage 1+2): Wi-Fi | Mobile data
    const/4 v3, 0x0
    const-string v4, "Wi-Fi"
    const-string v5, "Off"
    const/4 v6, 0x1
    const-string v7, "Mobile data"
    const-string v8, "3G"
    invoke-static/range {v3 .. v8}, Lcom/android/systemui/tassve/MiniPixelController;->buildRow(ILjava/lang/String;Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;)Landroid/widget/LinearLayout;
    move-result-object v3
    new-instance v4, Landroid/widget/LinearLayout$LayoutParams;
    const/4 v5, -0x1
    const/4 v6, -0x2
    invoke-direct {v4, v5, v6}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    iput v9, v4, Landroid/widget/LinearLayout$LayoutParams;->bottomMargin:I
    invoke-virtual {v2, v3, v4}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    # Row 1 (Stage 1+2): Sound | Auto-rotate
    const/4 v3, 0x2
    const-string v4, "Sound"
    const-string v5, "Ring"
    const/4 v6, 0x3
    const-string v7, "Auto-rotate"
    const-string v8, "On"
    invoke-static/range {v3 .. v8}, Lcom/android/systemui/tassve/MiniPixelController;->buildRow(ILjava/lang/String;Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;)Landroid/widget/LinearLayout;
    move-result-object v3
    new-instance v4, Landroid/widget/LinearLayout$LayoutParams;
    const/4 v5, -0x1
    const/4 v6, -0x2
    invoke-direct {v4, v5, v6}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    iput v9, v4, Landroid/widget/LinearLayout$LayoutParams;->bottomMargin:I
    invoke-virtual {v2, v3, v4}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    # Row 2 (Stage 2): Bluetooth | Airplane
    const/4 v3, 0x4
    const-string v4, "Bluetooth"
    const-string v5, "Off"
    const/4 v6, 0x5
    const-string v7, "Airplane"
    const-string v8, "Off"
    invoke-static/range {v3 .. v8}, Lcom/android/systemui/tassve/MiniPixelController;->buildRow(ILjava/lang/String;Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;)Landroid/widget/LinearLayout;
    move-result-object v3
    sput-object v3, Lcom/android/systemui/tassve/MiniPixelController;->sRow2:Landroid/view/View;
    const/16 v4, 0x8
    invoke-virtual {v3, v4}, Landroid/view/View;->setVisibility(I)V
    new-instance v4, Landroid/widget/LinearLayout$LayoutParams;
    const/4 v5, -0x1
    const/4 v6, -0x2
    invoke-direct {v4, v5, v6}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    iput v9, v4, Landroid/widget/LinearLayout$LayoutParams;->bottomMargin:I
    invoke-virtual {v2, v3, v4}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    # Row 3 (Stage 2): Battery | Settings
    const/4 v3, 0x6
    const-string v4, "Battery"
    const-string v5, "50%"
    const/4 v6, 0x7
    const-string v7, "Settings"
    const-string v8, "System"
    invoke-static/range {v3 .. v8}, Lcom/android/systemui/tassve/MiniPixelController;->buildRow(ILjava/lang/String;Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;)Landroid/widget/LinearLayout;
    move-result-object v3
    sput-object v3, Lcom/android/systemui/tassve/MiniPixelController;->sRow3:Landroid/view/View;
    const/16 v4, 0x8
    invoke-virtual {v3, v4}, Landroid/view/View;->setVisibility(I)V
    new-instance v4, Landroid/widget/LinearLayout$LayoutParams;
    const/4 v5, -0x1
    const/4 v6, -0x2
    invoke-direct {v4, v5, v6}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    iput v9, v4, Landroid/widget/LinearLayout$LayoutParams;->bottomMargin:I
    invoke-virtual {v2, v3, v4}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    # ── Expand / collapse pill handle (tap tag 8) ──
    new-instance v3, Landroid/widget/FrameLayout;
    invoke-direct {v3, v1}, Landroid/widget/FrameLayout;-><init>(Landroid/content/Context;)V
    const/4 v4, 0x1
    invoke-virtual {v3, v4}, Landroid/widget/FrameLayout;->setClickable(Z)V
    const-string v4, "Expand quick settings"
    invoke-virtual {v3, v4}, Landroid/widget/FrameLayout;->setContentDescription(Ljava/lang/CharSequence;)V
    new-instance v4, Lcom/android/systemui/tassve/MiniPixelClick;
    const/16 v5, 0x8
    invoke-direct {v4, v5}, Lcom/android/systemui/tassve/MiniPixelClick;-><init>(I)V
    invoke-virtual {v3, v4}, Landroid/widget/FrameLayout;->setOnClickListener(Landroid/view/View$OnClickListener;)V

    new-instance v4, Landroid/view/View;
    invoke-direct {v4, v1}, Landroid/view/View;-><init>(Landroid/content/Context;)V
    const v5, -0x919686    # #FF6E697A
    const/high16 v6, 0x40000000    # 2dp radius
    const/4 v7, 0x0
    invoke-static {v5, v6, v7, v7}, Lcom/android/systemui/tassve/MiniPixelController;->makeRoundBg(IFII)Landroid/graphics/drawable/GradientDrawable;
    move-result-object v5
    invoke-virtual {v4, v5}, Landroid/view/View;->setBackground(Landroid/graphics/drawable/Drawable;)V
    sput-object v4, Lcom/android/systemui/tassve/MiniPixelController;->sHandleBar:Landroid/view/View;
    new-instance v5, Landroid/widget/FrameLayout$LayoutParams;
    const/high16 v6, 0x42200000    # 40dp wide
    invoke-static {v6}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v6
    const/high16 v7, 0x40800000    # 4dp tall
    invoke-static {v7}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v7
    const/16 v8, 0x11    # CENTER
    invoke-direct {v5, v6, v7, v8}, Landroid/widget/FrameLayout$LayoutParams;-><init>(III)V
    invoke-virtual {v3, v4, v5}, Landroid/widget/FrameLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    new-instance v4, Landroid/widget/LinearLayout$LayoutParams;
    const/4 v5, -0x1
    const/high16 v6, 0x41a00000    # 20dp touch target
    invoke-static {v6}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v6
    invoke-direct {v4, v5, v6}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    invoke-virtual {v2, v3, v4}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    # ── Footer (Settings circle | Power circle | spacer | Clear all pill) ──
    const-string v2, "mp_footer_host"
    const-string v3, "id"
    invoke-static {v2, v3}, Lcom/android/systemui/tassve/MiniPixelController;->resId(Ljava/lang/String;Ljava/lang/String;)I
    move-result v2
    invoke-virtual {v0, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v2
    check-cast v2, Landroid/widget/LinearLayout;
    if-eqz v2, :cond_no_footer
    invoke-virtual {v2}, Landroid/widget/LinearLayout;->removeAllViews()V
    const/16 v3, 0x10
    invoke-virtual {v2, v3}, Landroid/widget/LinearLayout;->setGravity(I)V
    const/high16 v3, 0x41000000    # 8dp
    invoke-static {v3}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v3
    const/high16 v4, 0x40800000    # 4dp
    invoke-static {v4}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v4
    invoke-virtual {v2, v3, v4, v3, v4}, Landroid/widget/LinearLayout;->setPadding(IIII)V

    const/high16 v3, 0x42000000    # 32dp circle
    invoke-static {v3}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v3

    const/16 v4, 0x9
    const-string v5, "mp_ic_settings"
    invoke-static {v4, v5}, Lcom/android/systemui/tassve/MiniPixelController;->buildFooterBtn(ILjava/lang/String;)Landroid/widget/ImageView;
    move-result-object v4
    new-instance v5, Landroid/widget/LinearLayout$LayoutParams;
    invoke-direct {v5, v3, v3}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    iput v9, v5, Landroid/widget/LinearLayout$LayoutParams;->rightMargin:I
    invoke-virtual {v2, v4, v5}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    const/16 v4, 0xa
    const-string v5, "mp_ic_power"
    invoke-static {v4, v5}, Lcom/android/systemui/tassve/MiniPixelController;->buildFooterBtn(ILjava/lang/String;)Landroid/widget/ImageView;
    move-result-object v4
    new-instance v5, Landroid/widget/LinearLayout$LayoutParams;
    invoke-direct {v5, v3, v3}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    invoke-virtual {v2, v4, v5}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    new-instance v4, Landroid/widget/Space;
    invoke-direct {v4, v1}, Landroid/widget/Space;-><init>(Landroid/content/Context;)V
    new-instance v5, Landroid/widget/LinearLayout$LayoutParams;
    const/4 v6, 0x0
    const/4 v7, 0x0
    const/high16 v8, 0x3f800000
    invoke-direct {v5, v6, v7, v8}, Landroid/widget/LinearLayout$LayoutParams;-><init>(IIF)V
    invoke-virtual {v2, v4, v5}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    new-instance v4, Landroid/widget/TextView;
    invoke-direct {v4, v1}, Landroid/widget/TextView;-><init>(Landroid/content/Context;)V
    const-string v5, "Clear all"
    invoke-virtual {v4, v5}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    const/4 v5, 0x1
    const/high16 v6, 0x41300000    # 11dp
    invoke-virtual {v4, v5, v6}, Landroid/widget/TextView;->setTextSize(IF)V
    sget-object v5, Landroid/graphics/Typeface;->DEFAULT_BOLD:Landroid/graphics/Typeface;
    invoke-virtual {v4, v5}, Landroid/widget/TextView;->setTypeface(Landroid/graphics/Typeface;)V
    const/16 v5, 0x11
    invoke-virtual {v4, v5}, Landroid/widget/TextView;->setGravity(I)V
    const/high16 v5, 0x41600000    # 14dp
    invoke-static {v5}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v5
    const/4 v6, 0x0
    invoke-virtual {v4, v5, v6, v5, v6}, Landroid/widget/TextView;->setPadding(IIII)V
    const v5, -0xd4d6cd    # #FF2B2933
    const/high16 v6, 0x41800000    # 16dp
    const/4 v7, 0x0
    invoke-static {v5, v6, v7, v7}, Lcom/android/systemui/tassve/MiniPixelController;->makeRoundBg(IFII)Landroid/graphics/drawable/GradientDrawable;
    move-result-object v5
    invoke-virtual {v4, v5}, Landroid/widget/TextView;->setBackground(Landroid/graphics/drawable/Drawable;)V
    const/4 v5, 0x1
    invoke-virtual {v4, v5}, Landroid/widget/TextView;->setClickable(Z)V
    new-instance v5, Lcom/android/systemui/tassve/MiniPixelClick;
    const/16 v6, 0xb
    invoke-direct {v5, v6}, Lcom/android/systemui/tassve/MiniPixelClick;-><init>(I)V
    invoke-virtual {v4, v5}, Landroid/widget/TextView;->setOnClickListener(Landroid/view/View$OnClickListener;)V
    sput-object v4, Lcom/android/systemui/tassve/MiniPixelController;->sClearPill:Landroid/widget/TextView;
    new-instance v5, Landroid/widget/LinearLayout$LayoutParams;
    const/4 v6, -0x2
    const/high16 v7, 0x41f00000    # 30dp
    invoke-static {v7}, Lcom/android/systemui/tassve/MiniPixelController;->dp(F)I
    move-result v7
    invoke-direct {v5, v6, v7}, Landroid/widget/LinearLayout$LayoutParams;-><init>(II)V
    invoke-virtual {v2, v4, v5}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V
    :cond_no_footer

    # Register dynamic broadcast receiver (theme + live toggles)
    new-instance v2, Landroid/content/IntentFilter;
    invoke-direct {v2}, Landroid/content/IntentFilter;-><init>()V
    const-string v3, "com.tassve.ACTION_THEME_CHANGED"
    invoke-virtual {v2, v3}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V
    const-string v3, "android.net.wifi.WIFI_STATE_CHANGED"
    invoke-virtual {v2, v3}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V
    const-string v3, "android.intent.action.AIRPLANE_MODE"
    invoke-virtual {v2, v3}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V
    const-string v3, "android.media.RINGER_MODE_CHANGED"
    invoke-virtual {v2, v3}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V
    const-string v3, "android.intent.action.BATTERY_CHANGED"
    invoke-virtual {v2, v3}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V
    const-string v3, "android.bluetooth.adapter.action.STATE_CHANGED"
    invoke-virtual {v2, v3}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V
    new-instance v3, Lcom/android/systemui/tassve/MiniPixelReceiver;
    invoke-direct {v3}, Lcom/android/systemui/tassve/MiniPixelReceiver;-><init>()V
    invoke-virtual {v1, v3, v2}, Landroid/content/Context;->registerReceiver(Landroid/content/BroadcastReceiver;Landroid/content/IntentFilter;)Landroid/content/Intent;

    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->applyTheme()V
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    return-void
.end method

# ─── Stage 1 <-> Stage 2 ──────────────────────────────────────────────────

.method public static setExpanded(Z)V
    .registers 3
    sput-boolean p0, Lcom/android/systemui/tassve/MiniPixelController;->sExpanded:Z
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sBrightRow:Landroid/view/View;
    if-eqz p0, :cond_collapse
    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->animateIn(Landroid/view/View;)V
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sRow2:Landroid/view/View;
    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->animateIn(Landroid/view/View;)V
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sRow3:Landroid/view/View;
    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->animateIn(Landroid/view/View;)V
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->updateHandleColor()V
    return-void
    :cond_collapse
    const/16 v1, 0x8
    if-eqz v0, :cond_c1
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    :cond_c1
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sRow2:Landroid/view/View;
    if-eqz v0, :cond_c2
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    :cond_c2
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sRow3:Landroid/view/View;
    if-eqz v0, :cond_c3
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    :cond_c3
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->updateHandleColor()V
    return-void
.end method

.method public static toggleExpanded()V
    .registers 1
    sget-boolean v0, Lcom/android/systemui/tassve/MiniPixelController;->sExpanded:Z
    if-eqz v0, :cond_exp
    const/4 v0, 0x0
    goto :goto_set
    :cond_exp
    const/4 v0, 0x1
    :goto_set
    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->setExpanded(Z)V
    return-void
.end method

.method private static updateHandleColor()V
    .registers 4
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sHandleBar:Landroid/view/View;
    if-nez v0, :cond_ok
    return-void
    :cond_ok
    sget-boolean v1, Lcom/android/systemui/tassve/MiniPixelController;->sExpanded:Z
    if-eqz v1, :cond_dim
    sget v1, Lcom/android/systemui/tassve/MiniPixelController;->sAccentColor:I
    goto :goto_bg
    :cond_dim
    const v1, -0x919686    # #FF6E697A
    :goto_bg
    const/high16 v2, 0x40000000
    const/4 v3, 0x0
    invoke-static {v1, v2, v3, v3}, Lcom/android/systemui/tassve/MiniPixelController;->makeRoundBg(IFII)Landroid/graphics/drawable/GradientDrawable;
    move-result-object v1
    invoke-virtual {v0, v1}, Landroid/view/View;->setBackground(Landroid/graphics/drawable/Drawable;)V
    return-void
.end method

# ─── Dynamic Theme (reads Settings.System + broadcast) ────────────────────

.method public static applyTheme()V
    .registers 5
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;
    if-nez v0, :cond_ok
    return-void
    :cond_ok
    const-string v0, "tassve_accent_color"
    const v1, -0x2f4301    # #FFD0BCFF
    invoke-static {v0, v1}, Lcom/android/systemui/tassve/MiniPixelController;->loadColorKey(Ljava/lang/String;I)I
    move-result v0
    sput v0, Lcom/android/systemui/tassve/MiniPixelController;->sAccentColor:I

    const-string v1, "tassve_accent_on_color"
    const v2, -0xc7e18e    # #FF381E72
    invoke-static {v1, v2}, Lcom/android/systemui/tassve/MiniPixelController;->loadColorKey(Ljava/lang/String;I)I
    move-result v1
    sput v1, Lcom/android/systemui/tassve/MiniPixelController;->sAccentOnColor:I

    # Tint brightness icon + seekbar
    sget-object v2, Lcom/android/systemui/tassve/MiniPixelController;->sBrightIcon:Landroid/widget/ImageView;
    if-eqz v2, :cond_nobi
    invoke-virtual {v2, v0}, Landroid/widget/ImageView;->setColorFilter(I)V
    :cond_nobi
    sget-object v2, Lcom/android/systemui/tassve/MiniPixelController;->sBrightSeek:Landroid/widget/SeekBar;
    if-eqz v2, :cond_nobs
    invoke-virtual {v2}, Landroid/widget/SeekBar;->getProgressDrawable()Landroid/graphics/drawable/Drawable;
    move-result-object v3
    if-eqz v3, :cond_nopd
    instance-of v4, v3, Landroid/graphics/drawable/LayerDrawable;
    if-eqz v4, :cond_tint_all
    check-cast v3, Landroid/graphics/drawable/LayerDrawable;
    const v4, 0x0102000d    # android.R.id.progress
    invoke-virtual {v3, v4}, Landroid/graphics/drawable/LayerDrawable;->findDrawableByLayerId(I)Landroid/graphics/drawable/Drawable;
    move-result-object v3
    if-eqz v3, :cond_nopd
    :cond_tint_all
    sget-object v4, Landroid/graphics/PorterDuff$Mode;->SRC_IN:Landroid/graphics/PorterDuff$Mode;
    invoke-virtual {v3, v0, v4}, Landroid/graphics/drawable/Drawable;->setColorFilter(ILandroid/graphics/PorterDuff$Mode;)V
    :cond_nopd
    invoke-virtual {v2}, Landroid/widget/SeekBar;->getThumb()Landroid/graphics/drawable/Drawable;
    move-result-object v3
    if-eqz v3, :cond_nobs
    sget-object v4, Landroid/graphics/PorterDuff$Mode;->SRC_IN:Landroid/graphics/PorterDuff$Mode;
    invoke-virtual {v3, v0, v4}, Landroid/graphics/drawable/Drawable;->setColorFilter(ILandroid/graphics/PorterDuff$Mode;)V
    :cond_nobs
    sget-object v2, Lcom/android/systemui/tassve/MiniPixelController;->sClearPill:Landroid/widget/TextView;
    if-eqz v2, :cond_nocp
    invoke-virtual {v2, v0}, Landroid/widget/TextView;->setTextColor(I)V
    :cond_nocp
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->updateHandleColor()V
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->repaintAllPills()V
    return-void
.end method

.method private static stylePill(IZLjava/lang/String;Ljava/lang/String;)V
    .registers 9
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sPills:[Landroid/view/View;
    if-nez v0, :cond_ok
    return-void
    :cond_ok
    aget-object v1, v0, p0
    if-nez v1, :cond_has
    return-void
    :cond_has
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sActive:[Z
    aput-boolean p1, v0, p0

    if-eqz p1, :cond_off
    sget v0, Lcom/android/systemui/tassve/MiniPixelController;->sAccentColor:I
    const/high16 v2, 0x41800000    # 16dp pill radius
    const/4 v3, 0x0
    invoke-static {v0, v2, v3, v3}, Lcom/android/systemui/tassve/MiniPixelController;->makeRoundBg(IFII)Landroid/graphics/drawable/GradientDrawable;
    move-result-object v0
    sget v2, Lcom/android/systemui/tassve/MiniPixelController;->sAccentOnColor:I
    move v3, v2
    goto :goto_apply
    :cond_off
    const v0, -0xe2e4dc    # #FF1D1B24 card surface
    const/high16 v2, 0x41800000    # 16dp
    const/4 v3, 0x1
    const v4, -0xc5c8ba    # #FF3A3746 subtle border
    invoke-static {v0, v2, v3, v4}, Lcom/android/systemui/tassve/MiniPixelController;->makeRoundBg(IFII)Landroid/graphics/drawable/GradientDrawable;
    move-result-object v0
    const v2, -0xb100c    # #FFF4EFF4
    const v3, -0x4a4f40    # #FFB5B0C0
    :goto_apply
    invoke-virtual {v1, v0}, Landroid/view/View;->setBackground(Landroid/graphics/drawable/Drawable;)V

    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sIcons:[Landroid/widget/ImageView;
    aget-object v0, v0, p0
    if-eqz v0, :cond_noic
    const-string v4, "drawable"
    invoke-static {p3, v4}, Lcom/android/systemui/tassve/MiniPixelController;->resId(Ljava/lang/String;Ljava/lang/String;)I
    move-result v4
    if-eqz v4, :cond_noset
    invoke-virtual {v0, v4}, Landroid/widget/ImageView;->setImageResource(I)V
    :cond_noset
    invoke-virtual {v0, v2}, Landroid/widget/ImageView;->setColorFilter(I)V
    :cond_noic
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sTitles:[Landroid/widget/TextView;
    aget-object v0, v0, p0
    if-eqz v0, :cond_not
    invoke-virtual {v0, v2}, Landroid/widget/TextView;->setTextColor(I)V
    :cond_not
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sSubs:[Landroid/widget/TextView;
    aget-object v0, v0, p0
    if-eqz v0, :cond_nos
    invoke-virtual {v0, p2}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    invoke-virtual {v0, v3}, Landroid/widget/TextView;->setTextColor(I)V
    :cond_nos
    return-void
.end method

.method private static repaintAllPills()V
    .registers 6
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sPills:[Landroid/view/View;
    if-nez v0, :cond_ok
    return-void
    :cond_ok
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    return-void
.end method

# ─── Refresh real live Android states for all 8 pills ─────────────────────

.method public static refreshStates()V
    .registers 8
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;
    if-nez v0, :cond_ok
    return-void
    :cond_ok
    sget-object v1, Lcom/android/systemui/tassve/MiniPixelController;->sPills:[Landroid/view/View;
    if-nez v1, :cond_hasp
    return-void
    :cond_hasp
    invoke-virtual {v0}, Landroid/content/Context;->getContentResolver()Landroid/content/ContentResolver;
    move-result-object v1

    # Sync brightness slider
    :try_start_br
    sget-object v2, Lcom/android/systemui/tassve/MiniPixelController;->sBrightSeek:Landroid/widget/SeekBar;
    if-eqz v2, :cond_end_br
    const-string v3, "screen_brightness"
    const/16 v4, 0x66
    invoke-static {v1, v3, v4}, Landroid/provider/Settings$System;->getInt(Landroid/content/ContentResolver;Ljava/lang/String;I)I
    move-result v3
    invoke-virtual {v2, v3}, Landroid/widget/SeekBar;->setProgress(I)V
    :cond_end_br
    :try_end_br
    .catch Ljava/lang/Throwable; {:try_start_br .. :try_end_br} :catch_br
    :goto_after_br

    # 0: Wi-Fi
    const/4 v2, 0x0
    :try_start_w
    const-string v3, "wifi"
    invoke-virtual {v0, v3}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
    move-result-object v3
    check-cast v3, Landroid/net/wifi/WifiManager;
    if-eqz v3, :cond_w_end
    invoke-virtual {v3}, Landroid/net/wifi/WifiManager;->isWifiEnabled()Z
    move-result v2
    :cond_w_end
    :try_end_w
    .catch Ljava/lang/Throwable; {:try_start_w .. :try_end_w} :catch_w
    :goto_w
    const/4 v3, 0x0
    if-eqz v2, :cond_w_off
    const-string v4, "On"
    const-string v5, "mp_ic_wifi"
    goto :goto_w_st
    :cond_w_off
    const-string v4, "Off"
    const-string v5, "mp_ic_wifi_off"
    :goto_w_st
    invoke-static {v3, v2, v4, v5}, Lcom/android/systemui/tassve/MiniPixelController;->stylePill(IZLjava/lang/String;Ljava/lang/String;)V

    # 1: Mobile Data (reflect ConnectivityManager.getMobileDataEnabled)
    const/4 v2, 0x0
    :try_start_d
    const-string v3, "connectivity"
    invoke-virtual {v0, v3}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
    move-result-object v3
    if-eqz v3, :cond_d_end
    invoke-virtual {v3}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    move-result-object v4
    const-string v5, "getMobileDataEnabled"
    const/4 v6, 0x0
    new-array v6, v6, [Ljava/lang/Class;
    invoke-virtual {v4, v5, v6}, Ljava/lang/Class;->getMethod(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;
    move-result-object v4
    const/4 v5, 0x0
    new-array v5, v5, [Ljava/lang/Object;
    invoke-virtual {v4, v3, v5}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v3
    check-cast v3, Ljava/lang/Boolean;
    invoke-virtual {v3}, Ljava/lang/Boolean;->booleanValue()Z
    move-result v2
    :cond_d_end
    :try_end_d
    .catch Ljava/lang/Throwable; {:try_start_d .. :try_end_d} :catch_d
    :goto_d
    const/4 v3, 0x1
    if-eqz v2, :cond_d_off
    const-string v4, "3G"
    const-string v5, "mp_ic_data"
    goto :goto_d_st
    :cond_d_off
    const-string v4, "Off"
    const-string v5, "mp_ic_data_off"
    :goto_d_st
    invoke-static {v3, v2, v4, v5}, Lcom/android/systemui/tassve/MiniPixelController;->stylePill(IZLjava/lang/String;Ljava/lang/String;)V

    # 2: Sound (AudioManager ringer mode: 2=Ring, 1=Vibrate, 0=Silent)
    const/4 v2, 0x2
    :try_start_s
    const-string v3, "audio"
    invoke-virtual {v0, v3}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
    move-result-object v3
    check-cast v3, Landroid/media/AudioManager;
    if-eqz v3, :cond_s_end
    invoke-virtual {v3}, Landroid/media/AudioManager;->getRingerMode()I
    move-result v2
    :cond_s_end
    :try_end_s
    .catch Ljava/lang/Throwable; {:try_start_s .. :try_end_s} :catch_s
    :goto_s
    const/4 v3, 0x2
    const/4 v4, 0x2
    if-ne v2, v4, :cond_s_not2
    const/4 v4, 0x1
    const-string v5, "Ring"
    const-string v6, "mp_ic_sound_on"
    goto :goto_s_st
    :cond_s_not2
    const/4 v4, 0x1
    if-ne v2, v4, :cond_s_sil
    const/4 v4, 0x1
    const-string v5, "Vibrate"
    const-string v6, "mp_ic_sound_vibrate"
    goto :goto_s_st
    :cond_s_sil
    const/4 v4, 0x0
    const-string v5, "Silent"
    const-string v6, "mp_ic_sound_silent"
    :goto_s_st
    invoke-static {v3, v4, v5, v6}, Lcom/android/systemui/tassve/MiniPixelController;->stylePill(IZLjava/lang/String;Ljava/lang/String;)V

    # 3: Auto-rotate (Settings.System.ACCELEROMETER_ROTATION)
    const/4 v2, 0x0
    :try_start_r
    const-string v3, "accelerometer_rotation"
    const/4 v4, 0x0
    invoke-static {v1, v3, v4}, Landroid/provider/Settings$System;->getInt(Landroid/content/ContentResolver;Ljava/lang/String;I)I
    move-result v2
    :try_end_r
    .catch Ljava/lang/Throwable; {:try_start_r .. :try_end_r} :catch_r
    :goto_r
    const/4 v3, 0x3
    if-eqz v2, :cond_r_off
    const/4 v4, 0x1
    const-string v5, "On"
    goto :goto_r_st
    :cond_r_off
    const/4 v4, 0x0
    const-string v5, "Locked"
    :goto_r_st
    const-string v6, "mp_ic_rotate"
    invoke-static {v3, v4, v5, v6}, Lcom/android/systemui/tassve/MiniPixelController;->stylePill(IZLjava/lang/String;Ljava/lang/String;)V

    # 4: Bluetooth (null-safe on emulator)
    const/4 v2, 0x0
    const/4 v3, 0x0
    :try_start_bt
    invoke-static {}, Landroid/bluetooth/BluetoothAdapter;->getDefaultAdapter()Landroid/bluetooth/BluetoothAdapter;
    move-result-object v4
    if-eqz v4, :cond_bt_end
    const/4 v3, 0x1
    invoke-virtual {v4}, Landroid/bluetooth/BluetoothAdapter;->isEnabled()Z
    move-result v2
    :cond_bt_end
    :try_end_bt
    .catch Ljava/lang/Throwable; {:try_start_bt .. :try_end_bt} :catch_bt
    :goto_bt
    const/4 v4, 0x4
    if-eqz v3, :cond_bt_na
    if-eqz v2, :cond_bt_off
    const-string v5, "On"
    const-string v6, "mp_ic_bt"
    goto :goto_bt_st
    :cond_bt_off
    const-string v5, "Off"
    const-string v6, "mp_ic_bt_off"
    goto :goto_bt_st
    :cond_bt_na
    const-string v5, "Off"
    const-string v6, "mp_ic_bt_off"
    :goto_bt_st
    invoke-static {v4, v2, v5, v6}, Lcom/android/systemui/tassve/MiniPixelController;->stylePill(IZLjava/lang/String;Ljava/lang/String;)V

    # 5: Airplane mode (Settings.Global.AIRPLANE_MODE_ON)
    const/4 v2, 0x0
    :try_start_ap
    const-string v3, "airplane_mode_on"
    const/4 v4, 0x0
    invoke-static {v1, v3, v4}, Landroid/provider/Settings$Global;->getInt(Landroid/content/ContentResolver;Ljava/lang/String;I)I
    move-result v2
    :try_end_ap
    .catch Ljava/lang/Throwable; {:try_start_ap .. :try_end_ap} :catch_ap
    :goto_ap
    const/4 v3, 0x5
    if-eqz v2, :cond_ap_off
    const/4 v4, 0x1
    const-string v5, "On"
    goto :goto_ap_st
    :cond_ap_off
    const/4 v4, 0x0
    const-string v5, "Off"
    :goto_ap_st
    const-string v6, "mp_ic_airplane"
    invoke-static {v3, v4, v5, v6}, Lcom/android/systemui/tassve/MiniPixelController;->stylePill(IZLjava/lang/String;Ljava/lang/String;)V

    # 6: Battery (inactive card + % subtext)
    new-instance v2, Ljava/lang/StringBuilder;
    invoke-direct {v2}, Ljava/lang/StringBuilder;-><init>()V
    sget-boolean v3, Lcom/android/systemui/tassve/MiniPixelController;->sBatteryCharging:Z
    if-eqz v3, :cond_b_dis
    const-string v3, "Charging "
    invoke-virtual {v2, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    :cond_b_dis
    sget v3, Lcom/android/systemui/tassve/MiniPixelController;->sBatteryPct:I
    invoke-virtual {v2, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v3, "%"
    invoke-virtual {v2, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v2
    const/4 v3, 0x6
    sget-boolean v4, Lcom/android/systemui/tassve/MiniPixelController;->sBatteryCharging:Z
    const-string v5, "mp_ic_battery"
    invoke-static {v3, v4, v2, v5}, Lcom/android/systemui/tassve/MiniPixelController;->stylePill(IZLjava/lang/String;Ljava/lang/String;)V

    # 7: Settings shortcut
    const/4 v3, 0x7
    const/4 v4, 0x0
    const-string v5, "System"
    const-string v6, "mp_ic_settings"
    invoke-static {v3, v4, v5, v6}, Lcom/android/systemui/tassve/MiniPixelController;->stylePill(IZLjava/lang/String;Ljava/lang/String;)V

    return-void

    :catch_br
    move-exception v2
    goto/16 :goto_after_br
    :catch_w
    move-exception v3
    goto/16 :goto_w
    :catch_d
    move-exception v3
    goto/16 :goto_d
    :catch_s
    move-exception v3
    goto/16 :goto_s
    :catch_r
    move-exception v3
    goto/16 :goto_r
    :catch_bt
    move-exception v4
    goto/16 :goto_bt
    :catch_ap
    move-exception v3
    goto/16 :goto_ap
.end method

# ─── Click & Broadcast handlers ───────────────────────────────────────────

.method public static onAction(Landroid/view/View;I)V
    .registers 6
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;
    if-nez v0, :cond_ok
    return-void
    :cond_ok
    invoke-static {p0}, Lcom/android/systemui/tassve/MiniPixelController;->bounce(Landroid/view/View;)V
    invoke-virtual {v0}, Landroid/content/Context;->getContentResolver()Landroid/content/ContentResolver;
    move-result-object v1

    packed-switch p1, :pswitch_data
    return-void

    # 0: Toggle Wi-Fi
    :pswitch_wifi
    :try_start_w
    const-string v2, "wifi"
    invoke-virtual {v0, v2}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Landroid/net/wifi/WifiManager;
    if-eqz v2, :cond_w_done
    invoke-virtual {v2}, Landroid/net/wifi/WifiManager;->isWifiEnabled()Z
    move-result v3
    xor-int/lit8 v3, v3, 0x1
    invoke-virtual {v2, v3}, Landroid/net/wifi/WifiManager;->setWifiEnabled(Z)Z
    :cond_w_done
    :try_end_w
    .catch Ljava/lang/Throwable; {:try_start_w .. :try_end_w} :catch_sw
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    return-void
    :catch_sw
    move-exception v2
    const-string v2, "android.settings.WIFI_SETTINGS"
    invoke-static {v2}, Lcom/android/systemui/tassve/MiniPixelController;->launchSettings(Ljava/lang/String;)V
    return-void

    # 1: Mobile Data (reflect setMobileDataEnabled or open settings)
    :pswitch_data_toggle
    :try_start_d
    const-string v2, "connectivity"
    invoke-virtual {v0, v2}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
    move-result-object v2
    invoke-virtual {v2}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    move-result-object v3
    const-string v0, "getMobileDataEnabled"
    const/4 v1, 0x0
    new-array v1, v1, [Ljava/lang/Class;
    invoke-virtual {v3, v0, v1}, Ljava/lang/Class;->getMethod(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;
    move-result-object v0
    const/4 v1, 0x0
    new-array v1, v1, [Ljava/lang/Object;
    invoke-virtual {v0, v2, v1}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Ljava/lang/Boolean;
    invoke-virtual {v0}, Ljava/lang/Boolean;->booleanValue()Z
    move-result v0
    xor-int/lit8 v0, v0, 0x1
    const-string v1, "setMobileDataEnabled"
    const/4 p0, 0x1
    new-array p0, p0, [Ljava/lang/Class;
    const/4 p1, 0x0
    sget-object v3, Ljava/lang/Boolean;->TYPE:Ljava/lang/Class;
    aput-object v3, p0, p1
    invoke-virtual {v2}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    move-result-object v3
    invoke-virtual {v3, v1, p0}, Ljava/lang/Class;->getMethod(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;
    move-result-object v1
    const/4 p0, 0x1
    new-array p0, p0, [Ljava/lang/Object;
    const/4 p1, 0x0
    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v0
    aput-object v0, p0, p1
    invoke-virtual {v1, v2, p0}, Ljava/lang/reflect/Method;->invoke(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;
    :try_end_d
    .catch Ljava/lang/Throwable; {:try_start_d .. :try_end_d} :catch_sd
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    return-void
    :catch_sd
    move-exception v2
    const-string v2, "android.settings.DATA_ROAMING_SETTINGS"
    invoke-static {v2}, Lcom/android/systemui/tassve/MiniPixelController;->launchSettings(Ljava/lang/String;)V
    return-void

    # 2: Cycle Sound (Ring -> Vibrate -> Silent -> Ring)
    :pswitch_sound
    :try_start_s
    const-string v2, "audio"
    invoke-virtual {v0, v2}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Landroid/media/AudioManager;
    if-eqz v2, :cond_s_done
    invoke-virtual {v2}, Landroid/media/AudioManager;->getRingerMode()I
    move-result v3
    add-int/lit8 v3, v3, -0x1
    if-gez v3, :cond_s_set
    const/4 v3, 0x2
    :cond_s_set
    invoke-virtual {v2, v3}, Landroid/media/AudioManager;->setRingerMode(I)V
    :cond_s_done
    :try_end_s
    .catch Ljava/lang/Throwable; {:try_start_s .. :try_end_s} :catch_ss
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    return-void
    :catch_ss
    move-exception v2
    return-void

    # 3: Toggle Auto-Rotate
    :pswitch_rotate
    :try_start_r
    const-string v2, "accelerometer_rotation"
    const/4 v3, 0x0
    invoke-static {v1, v2, v3}, Landroid/provider/Settings$System;->getInt(Landroid/content/ContentResolver;Ljava/lang/String;I)I
    move-result v3
    xor-int/lit8 v3, v3, 0x1
    invoke-static {v1, v2, v3}, Landroid/provider/Settings$System;->putInt(Landroid/content/ContentResolver;Ljava/lang/String;I)Z
    :try_end_r
    .catch Ljava/lang/Throwable; {:try_start_r .. :try_end_r} :catch_sr
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    return-void
    :catch_sr
    move-exception v2
    return-void

    # 4: Toggle Bluetooth
    :pswitch_bt
    :try_start_bt
    invoke-static {}, Landroid/bluetooth/BluetoothAdapter;->getDefaultAdapter()Landroid/bluetooth/BluetoothAdapter;
    move-result-object v2
    if-nez v2, :cond_bt_has
    const-string v2, "android.settings.BLUETOOTH_SETTINGS"
    invoke-static {v2}, Lcom/android/systemui/tassve/MiniPixelController;->launchSettings(Ljava/lang/String;)V
    return-void
    :cond_bt_has
    invoke-virtual {v2}, Landroid/bluetooth/BluetoothAdapter;->isEnabled()Z
    move-result v3
    if-eqz v3, :cond_bt_en
    invoke-virtual {v2}, Landroid/bluetooth/BluetoothAdapter;->disable()Z
    goto :goto_bt_done
    :cond_bt_en
    invoke-virtual {v2}, Landroid/bluetooth/BluetoothAdapter;->enable()Z
    :goto_bt_done
    :try_end_bt
    .catch Ljava/lang/Throwable; {:try_start_bt .. :try_end_bt} :catch_sbt
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    return-void
    :catch_sbt
    move-exception v2
    return-void

    # 5: Toggle Airplane Mode
    :pswitch_airplane
    :try_start_ap
    const-string v2, "airplane_mode_on"
    const/4 v3, 0x0
    invoke-static {v1, v2, v3}, Landroid/provider/Settings$Global;->getInt(Landroid/content/ContentResolver;Ljava/lang/String;I)I
    move-result v3
    xor-int/lit8 v3, v3, 0x1
    invoke-static {v1, v2, v3}, Landroid/provider/Settings$Global;->putInt(Landroid/content/ContentResolver;Ljava/lang/String;I)Z
    new-instance v2, Landroid/content/Intent;
    const-string p0, "android.intent.action.AIRPLANE_MODE"
    invoke-direct {v2, p0}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V
    const-string p0, "state"
    if-eqz v3, :cond_ap_f
    const/4 v3, 0x1
    goto :goto_ap_put
    :cond_ap_f
    const/4 v3, 0x0
    :goto_ap_put
    invoke-virtual {v2, p0, v3}, Landroid/content/Intent;->putExtra(Ljava/lang/String;Z)Landroid/content/Intent;
    invoke-virtual {v0, v2}, Landroid/content/Context;->sendBroadcast(Landroid/content/Intent;)V
    :try_end_ap
    .catch Ljava/lang/Throwable; {:try_start_ap .. :try_end_ap} :catch_sap
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    return-void
    :catch_sap
    move-exception v2
    return-void

    # 6: Battery -> power usage summary
    :pswitch_battery
    const-string v2, "android.intent.action.POWER_USAGE_SUMMARY"
    invoke-static {v2}, Lcom/android/systemui/tassve/MiniPixelController;->launchSettings(Ljava/lang/String;)V
    return-void

    # 7 & 9: Settings
    :pswitch_settings
    const-string v2, "android.settings.SETTINGS"
    invoke-static {v2}, Lcom/android/systemui/tassve/MiniPixelController;->launchSettings(Ljava/lang/String;)V
    return-void

    # 8: Expand / Collapse Stage 1 <-> Stage 2
    :pswitch_handle
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->toggleExpanded()V
    return-void

    # 10: Power / Sleep
    :pswitch_power
    :try_start_pw
    const-string v2, "power"
    invoke-virtual {v0, v2}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Landroid/os/PowerManager;
    if-eqz v2, :cond_pw_done
    invoke-static {}, Landroid/os/SystemClock;->uptimeMillis()J
    move-result-wide v0
    invoke-virtual {v2, v0, v1}, Landroid/os/PowerManager;->goToSleep(J)V
    :cond_pw_done
    :try_end_pw
    .catch Ljava/lang/Throwable; {:try_start_pw .. :try_end_pw} :catch_spw
    return-void
    :catch_spw
    move-exception v2
    const-string v2, "android.settings.DEVICE_INFO_SETTINGS"
    invoke-static {v2}, Lcom/android/systemui/tassve/MiniPixelController;->launchSettings(Ljava/lang/String;)V
    return-void

    # 11: Clear all notifications (invokes stock mClearButton click listener)
    :pswitch_clear
    :try_start_cl
    sget-object v2, Lcom/android/systemui/tassve/MiniPixelController;->sBar:Lcom/android/systemui/statusbar/phone/PhoneStatusBar;
    if-eqz v2, :cond_cl_done
    iget-object v2, v2, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mClearButton:Landroid/view/View;
    if-eqz v2, :cond_cl_done
    invoke-virtual {v2}, Landroid/view/View;->performClick()Z
    :cond_cl_done
    :try_end_cl
    .catch Ljava/lang/Throwable; {:try_start_cl .. :try_end_cl} :catch_scl
    return-void
    :catch_scl
    move-exception v2
    return-void

    :pswitch_data
    .packed-switch 0x0
        :pswitch_wifi
        :pswitch_data_toggle
        :pswitch_sound
        :pswitch_rotate
        :pswitch_bt
        :pswitch_airplane
        :pswitch_battery
        :pswitch_settings
        :pswitch_handle
        :pswitch_settings
        :pswitch_power
        :pswitch_clear
    .end packed-switch
.end method

.method public static setBrightness(I)V
    .registers 4
    sget-object v0, Lcom/android/systemui/tassve/MiniPixelController;->sCtx:Landroid/content/Context;
    if-nez v0, :cond_ok
    return-void
    :cond_ok
    const/16 v1, 0xa    # min 10 so screen never goes pitch black
    if-ge p0, v1, :cond_chk_max
    move p0, v1
    :cond_chk_max
    const/16 v1, 0xff
    if-le p0, v1, :cond_put
    move p0, v1
    :cond_put
    :try_start
    invoke-virtual {v0}, Landroid/content/Context;->getContentResolver()Landroid/content/ContentResolver;
    move-result-object v1
    const-string v2, "screen_brightness_mode"
    const/4 v0, 0x0
    invoke-static {v1, v2, v0}, Landroid/provider/Settings$System;->putInt(Landroid/content/ContentResolver;Ljava/lang/String;I)Z
    const-string v2, "screen_brightness"
    invoke-static {v1, v2, p0}, Landroid/provider/Settings$System;->putInt(Landroid/content/ContentResolver;Ljava/lang/String;I)Z
    :try_end
    .catch Ljava/lang/Throwable; {:try_start .. :try_end} :catch_err
    return-void
    :catch_err
    move-exception v0
    return-void
.end method

.method public static onBroadcast(Landroid/content/Intent;)V
    .registers 6
    if-nez p0, :cond_ok
    return-void
    :cond_ok
    invoke-virtual {p0}, Landroid/content/Intent;->getAction()Ljava/lang/String;
    move-result-object v0
    if-nez v0, :cond_has
    return-void
    :cond_has
    const-string v1, "android.intent.action.BATTERY_CHANGED"
    invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v1
    if-eqz v1, :cond_chk_theme
    const-string v1, "level"
    const/16 v2, 0x32
    invoke-virtual {p0, v1, v2}, Landroid/content/Intent;->getIntExtra(Ljava/lang/String;I)I
    move-result v1
    const-string v2, "scale"
    const/16 v3, 0x64
    invoke-virtual {p0, v2, v3}, Landroid/content/Intent;->getIntExtra(Ljava/lang/String;I)I
    move-result v2
    if-lez v2, :cond_pct_done
    mul-int/lit8 v1, v1, 0x64
    div-int/2addr v1, v2
    sput v1, Lcom/android/systemui/tassve/MiniPixelController;->sBatteryPct:I
    :cond_pct_done
    const-string v1, "status"
    const/4 v2, 0x1
    invoke-virtual {p0, v1, v2}, Landroid/content/Intent;->getIntExtra(Ljava/lang/String;I)I
    move-result v1
    const/4 v2, 0x2    # CHARGING
    if-eq v1, v2, :cond_chg
    const/4 v2, 0x5    # FULL
    if-ne v1, v2, :cond_notchg
    :cond_chg
    const/4 v1, 0x1
    goto :goto_setchg
    :cond_notchg
    const/4 v1, 0x0
    :goto_setchg
    sput-boolean v1, Lcom/android/systemui/tassve/MiniPixelController;->sBatteryCharging:Z
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    return-void

    :cond_chk_theme
    const-string v1, "com.tassve.ACTION_THEME_CHANGED"
    invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v1
    if-eqz v1, :cond_other
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->applyTheme()V
    return-void

    :cond_other
    invoke-static {}, Lcom/android/systemui/tassve/MiniPixelController;->refreshStates()V
    return-void
.end method
