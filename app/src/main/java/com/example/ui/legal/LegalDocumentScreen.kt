package com.example.ui.legal

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class LegalSection(
    val key: String,
    val tabLabel: String,
    val fullTitle: String,
    val icon: ImageVector
) {
    TERMS("terms", "Terms", "Terms & Conditions", Icons.Default.Gavel),
    PRIVACY("privacy", "Privacy", "Privacy Policy", Icons.Default.PrivacyTip),
    DISCLAIMER("disclaimer", "Disclaimer", "Disclaimer", Icons.Default.Info);

    companion object {
        fun fromKey(key: String?): LegalSection {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: TERMS
        }
    }
}

private data class LegalClause(
    val heading: String,
    val body: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalDocumentScreen(
    initialSection: LegalSection = LegalSection.TERMS,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var selectedSection by remember(initialSection) { mutableStateOf(initialSection) }
    val isDark = isSystemInDarkTheme()

    val topBarContent: @Composable () -> Unit = {
        TopAppBar(
            title = {
                Text(
                    text = selectedSection.fullTitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("legal_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        )
    }

    val isTopBarHoisted = com.example.ui.navigation.RegisterStationaryTopBar(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        content = topBarContent
    )

    Scaffold(
        containerColor = if (isTopBarHoisted) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer,
        contentWindowInsets = if (isTopBarHoisted) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (!isTopBarHoisted) {
                topBarContent()
            }
        }
    ) { padding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
            shape = if (isTopBarHoisted) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
            ) {
                // Smooth Sliding Pill Switch for all 3 Legal Documents in one screen
                val sections = LegalSection.entries
                val selectedIndex = sections.indexOf(selectedSection).coerceAtLeast(0)
                val pillProgress by animateFloatAsState(
                    targetValue = selectedIndex.toFloat(),
                    animationSpec = tween(
                        durationMillis = 320,
                        easing = FastOutSlowInEasing
                    ),
                    label = "legal_pill_slide"
                )

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.55f else 0.7f))
                        .padding(4.dp)
                ) {
                    val segmentWidth = maxWidth / sections.size

                    // Sliding Active Pill Indicator
                    Surface(
                        modifier = Modifier
                            .offset(x = segmentWidth * pillProgress)
                            .width(segmentWidth)
                            .fillMaxHeight(),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        shadowElevation = 2.dp
                    ) {}

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        sections.forEach { section ->
                            val isSelected = selectedSection == section
                            val tabTextColor by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                animationSpec = tween(durationMillis = 260),
                                label = "legal_tab_color_${section.key}"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        if (selectedSection != section) {
                                            selectedSection = section
                                        }
                                    }
                                    .testTag("legal_tab_${section.key}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = section.tabLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = tabTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.8.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )

                AnimatedContent(
                    targetState = selectedSection,
                    transitionSpec = {
                        val movingForward = targetState.ordinal > initialState.ordinal
                        val slideOffset = if (movingForward) { width: Int -> width / 3 } else { width: Int -> -width / 3 }
                        val exitOffset = if (movingForward) { width: Int -> -width / 3 } else { width: Int -> width / 3 }
                        (slideInHorizontally(
                            initialOffsetX = slideOffset,
                            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                        ) + fadeIn(animationSpec = tween(durationMillis = 260))).togetherWith(
                            slideOutHorizontally(
                                targetOffsetX = exitOffset,
                                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                            ) + fadeOut(animationSpec = tween(durationMillis = 200))
                        )
                    },
                    label = "legal_content_transition",
                    modifier = Modifier.fillMaxSize()
                ) { activeSection ->
                    val sectionScrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(sectionScrollState)
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Document Header Banner
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = if (isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                if (isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = activeSection.icon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Time Bill — ${activeSection.fullTitle}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Last Updated: December 2026 • Version 1.0.0",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        val clauses = remember(activeSection) {
                            when (activeSection) {
                                LegalSection.TERMS -> termsAndConditionsClauses()
                                LegalSection.PRIVACY -> privacyPolicyClauses()
                                LegalSection.DISCLAIMER -> disclaimerClauses()
                            }
                        }

                        clauses.forEach { clause ->
                            LegalClauseCard(clause = clause, isDark = isDark)
                        }

                        // Footer Contact Box
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.35f else 0.45f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Need Help or Have Legal Questions?",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Developer Support: ranaarunkumar5@gmail.com\nApp Package: com.arun.timebillmanagement",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 18.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun LegalClauseCard(
    clause: LegalClause,
    isDark: Boolean
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 0.9.dp,
            color = if (isDark) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            else Color.LightGray.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = clause.heading,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = clause.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                lineHeight = 20.sp
            )
        }
    }
}

private fun termsAndConditionsClauses(): List<LegalClause> = listOf(
    LegalClause(
        heading = "1. Acceptance of Terms",
        body = "By downloading, installing, creating an account, or using the Time Bill mobile application (\"App\"), you agree to be legally bound by these Terms & Conditions, our Privacy Policy, and our Disclaimer. If you do not agree with any part of these terms, please discontinue use of the App immediately."
    ),
    LegalClause(
        heading = "2. Description of Service",
        body = "Time Bill is a professional time-tracking, hourly billing, customer ledger, payment record, expense tracking, and PDF invoice management application designed for service providers, machinery operators, freelancers, and small businesses. Features include live work timers, manual job entry, service rate configuration, customer payment histories, business analytics, and offline-first cloud synchronization."
    ),
    LegalClause(
        heading = "3. User Accounts & Authentication",
        body = "To access cloud backup and multi-device synchronization, you must register using a valid email address and password or authenticate via Google Sign-In. You are solely responsible for maintaining the confidentiality of your login credentials and for all activities performed under your account. You agree to provide accurate business and contact information and notify us immediately of any unauthorized access."
    ),
    LegalClause(
        heading = "4. User Content & Business Records Ownership",
        body = "You retain 100% ownership and control over all business records you enter into Time Bill, including customer names, phone numbers, village/address details, job durations, billing rates, payment entries, expenses, and generated PDF invoices. You confirm that you have the lawful right and consent to store your customers' contact information and communicate with them via phone calls, WhatsApp, or shared PDF invoices."
    ),
    LegalClause(
        heading = "5. Acceptable Use Policy",
        body = "You agree not to misuse the App. Prohibited conduct includes: (a) using the App for fraudulent invoicing, illegal transactions, or harassment; (b) attempting to bypass authentication, reverse-engineer, decompile, or tamper with security controls; (c) uploading malicious content or attempting to access another user's private records; or (d) disrupting cloud synchronization infrastructure."
    ),
    LegalClause(
        heading = "6. Offline Access & Cloud Synchronization",
        body = "Time Bill stores your records locally on your device for responsive performance and synchronizes encrypted data to Google Cloud Firestore when an internet connection is available. While we strive for high availability, temporary service interruptions may occur due to network conditions or third-party cloud maintenance."
    ),
    LegalClause(
        heading = "7. Account Termination & Data Deletion",
        body = "You may stop using Time Bill at any time. You can permanently erase all of your business records directly inside the App via Settings → Erase All Data, or request complete account and data deletion by emailing ranaarunkumar5@gmail.com. We reserve the right to suspend or terminate accounts that violate these Terms or applicable laws."
    ),
    LegalClause(
        heading = "8. Intellectual Property",
        body = "All software code, user interface designs, graphics, logos, icons, and branding associated with Time Bill are the intellectual property of the developer and protected by applicable copyright and trademark laws. You are granted a limited, non-exclusive, non-transferable, revocable license to use the App for personal or commercial business record-keeping."
    ),
    LegalClause(
        heading = "9. Updates & Modifications to Terms",
        body = "We may update these Terms & Conditions periodically to reflect new features, legal requirements, or Google Play and App Store policy updates. Continued use of the App after updated terms are posted constitutes acceptance of the revised terms."
    ),
    LegalClause(
        heading = "10. Governing Law & Contact",
        body = "These Terms shall be governed by and construed in accordance with the applicable laws of India, without regard to conflict-of-law principles. For any questions regarding these Terms, contact us at ranaarunkumar5@gmail.com."
    )
)

private fun privacyPolicyClauses(): List<LegalClause> = listOf(
    LegalClause(
        heading = "1. Commitment to Your Privacy",
        body = "Your privacy is fundamental to Time Bill. This Privacy Policy explains clearly what information we collect, how it is used, how it is protected, and what choices and deletion rights you have, in compliance with Google Play User Data Policy and applicable data protection laws."
    ),
    LegalClause(
        heading = "2. Information We Collect",
        body = "We collect only the information strictly necessary to provide the App's core features:\n• Account & Profile Information: Full name, email address, optional business name, mobile number, village/location, default billing rate, and optional profile photo you explicitly choose.\n• Business & Ledger Data You Enter: Customer details (name, mobile number, village/address, notes), service types and hourly rates, work timer logs, jobs, payment history records, and business expense entries.\n• Technical & Connectivity Status: Basic network availability checks to trigger automatic cloud synchronization when you reconnect."
    ),
    LegalClause(
        heading = "3. How We Use Your Information",
        body = "Your data is used exclusively to:\n• Authenticate your account securely via Firebase Authentication or Google Sign-In.\n• Calculate job durations, billing amounts, pending dues, and business profit reports.\n• Generate PDF invoices on your device when you tap Share Invoice.\n• Back up and synchronize your records privately across your devices.\nWe NEVER sell, rent, trade, or share your personal or customer data with third-party advertisers or data brokers."
    ),
    LegalClause(
        heading = "4. Device Permissions Explained",
        body = "Time Bill adheres to strict least-privilege permission practices:\n• Internet & Network State: Required for account login and cloud backup/sync.\n• Notifications & Foreground Service (Special Use): Used solely to display a persistent live stopwatch notification while you actively run a work timer so your billing timer is not interrupted in the background.\n• Photo Picker (Zero Storage Permission): Selecting a profile photo uses Android's built-in privacy-preserving Photo Picker; we do not request broad access to your device gallery or files.\n• Phone & WhatsApp Actions: Tapping Call or WhatsApp opens your device's dialer or WhatsApp app only at your explicit request."
    ),
    LegalClause(
        heading = "5. Data Storage, Encryption & Security",
        body = "Your business data is cached locally in an on-device SQLite (Room) database and synchronized to Google Cloud Firestore under strict per-user authentication rules so only your authenticated account can read or write your records. Sensitive business payloads are encrypted before cloud transmission using strong AES encryption, and all network traffic is protected in transit via HTTPS/TLS."
    ),
    LegalClause(
        heading = "6. Third-Party Services",
        body = "Time Bill relies on trusted Google infrastructure services to operate:\n• Google Firebase Authentication (Email/Password & Google Sign-In)\n• Google Cloud Firestore (Encrypted cloud database synchronization)\nThese providers process data solely to deliver authentication and cloud storage in accordance with Google's Privacy Policy and security standards. Time Bill does not integrate third-party advertising SDKs."
    ),
    LegalClause(
        heading = "7. Data Retention & Your Deletion Rights",
        body = "We retain your records for as long as your account remains active so your business ledger stays available. You have full control over your data:\n• In-App Deletion: You can delete individual customers, services, jobs, or permanently clear all stored business records anytime under Settings → Erase All Data.\n• Full Account Deletion Request: To request permanent deletion of your Firebase Authentication account and all associated cloud data, email ranaarunkumar5@gmail.com from your registered email address. Verified requests are completed within 7 business days."
    ),
    LegalClause(
        heading = "8. Children's Privacy",
        body = "Time Bill is a business management utility intended for adult users and business operators. It is not directed to children under the age of 13 (or the minimum digital consent age in your jurisdiction), and we do not knowingly collect personal information from children. If you believe a child has provided personal data, please contact us immediately for prompt removal."
    ),
    LegalClause(
        heading = "9. Policy Updates & Contact Information",
        body = "We may revise this Privacy Policy when necessary to reflect app improvements or regulatory changes. Any updates will be published inside the App with an updated effective date. For privacy questions, data access, or deletion requests, contact: ranaarunkumar5@gmail.com."
    )
)

private fun disclaimerClauses(): List<LegalClause> = listOf(
    LegalClause(
        heading = "1. Business Productivity Utility Only",
        body = "Time Bill is provided strictly as a time-tracking, job-logging, and billing record-keeping utility. Nothing within the App constitutes professional accounting, bookkeeping, tax, GST, legal, auditing, or financial advice. For tax compliance, statutory invoicing, or financial reporting, please consult a qualified chartered accountant or legal advisor."
    ),
    LegalClause(
        heading = "2. Accuracy of Billing & Calculations",
        body = "All time durations, hourly rates, discounts, additional charges, invoice totals, payment balances, and profit summaries are calculated solely from the inputs provided by you. You are responsible for reviewing and verifying all figures, customer names, and payment statuses before issuing PDF invoices or settling accounts with clients."
    ),
    LegalClause(
        heading = "3. No Payment Processing or Financial Custody",
        body = "Time Bill is a ledger and record-keeping tool only. When you record a payment as Cash, UPI / Online, Bank Transfer, or Cheque, the App only logs that entry for your personal records. Time Bill does NOT process money transfers, collect payments, access bank accounts, act as a payment gateway, or guarantee settlement between you and your customers."
    ),
    LegalClause(
        heading = "4. External Apps & Third-Party Links",
        body = "Features such as dialing a customer's phone number, opening WhatsApp reminders, or sharing generated PDF invoices rely on external third-party applications installed on your device. We are not responsible for the availability, privacy practices, messaging fees, or terms of service of third-party apps or telecom carriers."
    ),
    LegalClause(
        heading = "5. Service Availability & Data Responsibility",
        body = "While Time Bill implements offline local storage and encrypted cloud backup for dependability, mobile devices, battery savers, operating system restrictions, and internet outages may affect background timers or real-time sync. The App is provided on an \"AS IS\" and \"AS AVAILABLE\" basis without warranties of any kind, express or implied."
    ),
    LegalClause(
        heading = "6. Limitation of Liability",
        body = "To the maximum extent permitted by applicable law, the developer of Time Bill shall not be liable for any direct, indirect, incidental, special, or consequential damages — including lost profits, billing disputes, business interruption, or data loss — arising out of or relating to your use or inability to use the App."
    )
)
