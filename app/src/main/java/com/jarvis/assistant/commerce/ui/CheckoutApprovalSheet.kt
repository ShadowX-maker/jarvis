package com.jarvis.assistant.commerce.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.commerce.CommerceItem
import com.jarvis.assistant.commerce.PaymentRecommendation
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.util.Locale

/**
 * Mandatory confirmation HUD card/sheet displayed strictly BEFORE any
 * `"Pay"`, `"Place Order"`, `"Checkout"`, or `"₹"` button tap.
 * Hands off cleanly to manual biometric/UPI PIN/OTP completion.
 */
@Composable
fun CheckoutApprovalSheet(
    item: CommerceItem,
    payment: PaymentRecommendation,
    onConfirmProceed: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .premiumGlassCard(cornerRadius = 18.dp, activeGlow = true, accentColor = palette.warning)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CHECKOUT APPROVAL",
                color = palette.warning,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = item.platform.uppercase(Locale.ROOT),
                color = palette.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Text(
            text = item.title,
            color = palette.primary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("NET TOTAL PAYABLE", color = palette.textMuted, fontSize = 10.sp)
                Text(
                    text = "₹${String.format(Locale.US, "%.0f", item.netTotalInr)}",
                    color = palette.success,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("ETA · ${item.etaMinutes} min", color = palette.secondary, fontSize = 11.sp)
                Text("Deliver to: ${item.addressLabel}", color = palette.textMuted, fontSize = 10.sp)
            }
        }

        if (item.couponCode != null && item.couponDiscountInr > 0.0) {
            Text(
                text = "Coupon applied: ${item.couponCode} (−₹${item.couponDiscountInr.toInt()})",
                color = palette.success,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }

        if (item.isFakeDiscountFlagged) {
            Text(
                text = "Warning: Price history indicates inflated MRP / possible fake discount.",
                color = palette.error,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.accentContainer)
                .padding(10.dp)
        ) {
            Text("PAYMENT: ${payment.recommendedMethod}", color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(payment.reason, color = palette.secondary, fontSize = 11.sp)
        }

        Text(
            text = "F.R.I.D.A.Y. never reads or enters your UPI PIN, CVV, or OTP.",
            color = palette.textMuted,
            fontSize = 10.sp
        )

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("Cancel", color = palette.secondary)
            }
            Button(
                onClick = onConfirmProceed,
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                modifier = Modifier.weight(2f)
            ) {
                Text("Proceed to Pay (Manual PIN)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
