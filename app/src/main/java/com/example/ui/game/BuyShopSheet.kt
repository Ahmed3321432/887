package com.example.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ArmorPurchase
import com.example.model.EconomyEngine
import com.example.model.WeaponId
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalBorder
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalObsidian
import com.example.ui.theme.TacticalSlate
import com.example.ui.theme.TacticalSurfaceHigh

@Composable
fun BuyShopOverlay(
    credits: Int,
    currentWeapon: WeaponId,
    currentArmor: Int,
    remainingSec: Int,
    canSkipPhase: Boolean,
    onBuyWeapon: (WeaponId) -> Unit,
    onBuyAmmo: () -> Unit,
    onBuyArmor: (ArmorPurchase) -> Unit,
    onSkipOrClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = TacticalSlate.copy(alpha = 0.96f),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .border(1.5.dp, TacticalAmber.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("متجر الشراء السريع", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "الوقت المتبقي: ${remainingSec}ث • الرصيد: $$credits",
                            style = MaterialTheme.typography.labelLarge,
                            color = TacticalEmerald
                        )
                    }
                    IconButton(onClick = onSkipOrClose) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق المتجر")
                    }
                }

                // Armor & Ammo Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ArmorPurchase.entries.forEach { armor ->
                        val affordable = EconomyEngine.canAffordArmor(credits, currentArmor, armor)
                        val owned = currentArmor >= armor.armorPoints
                        Surface(
                            color = TacticalSurfaceHigh,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .border(
                                    1.dp,
                                    if (owned) TacticalCyan else if (affordable) TacticalEmerald.copy(alpha = 0.6f) else TacticalBorder,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable(enabled = affordable) { onBuyArmor(armor) }
                                .padding(10.dp)
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Shield, contentDescription = null, tint = TacticalCyan, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(armor.displayNameAr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    text = if (owned) "مجهّز (${currentArmor} AP)" else "$${armor.price}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (owned) TacticalCyan else if (affordable) TacticalEmerald else Color.Gray
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onBuyAmmo,
                    enabled = credits >= currentWeapon.ammoPackPrice,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("تعبئة ذخيرة ${currentWeapon.displayNameEn} ($${currentWeapon.ammoPackPrice})")
                }

                Text("الأسلحة التكتيكية", style = MaterialTheme.typography.labelLarge, color = TacticalAmber)

                WeaponId.entries.forEach { w ->
                    val isEquipped = currentWeapon == w
                    val canBuy = EconomyEngine.canAffordWeapon(credits, w) && !isEquipped
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isEquipped) TacticalAmber.copy(alpha = 0.16f) else TacticalSurfaceHigh)
                            .border(
                                1.dp,
                                if (isEquipped) TacticalAmber else TacticalBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable(enabled = canBuy) { onBuyWeapon(w) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("buy_weapon_${w.name.lowercase()}"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(w.displayNameAr, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "ضرر ${w.damage} • ارتداد ${(w.recoilKick * 100).toInt()} • مدى ${w.effectiveRangeM.toInt()}م",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = when {
                                isEquipped -> "مجهّز"
                                w.price == 0 -> "مجاني"
                                else -> "$${w.price}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = when {
                                isEquipped -> TacticalAmber
                                canBuy -> TacticalEmerald
                                else -> Color.Gray
                            }
                        )
                    }
                }

                Button(
                    onClick = onSkipOrClose,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TacticalAmber,
                        contentColor = TacticalObsidian
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("start_combat_now_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (canSkipPhase) "جاهز • ابدأ الاشتباك" else "إخفاء المتجر",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun Modifier.size(dp: androidx.compose.ui.unit.Dp) = this.width(dp).height(dp)
