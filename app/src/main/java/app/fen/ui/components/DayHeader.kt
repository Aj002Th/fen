package app.fen.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fen.ui.theme.Fen
import app.fen.ui.theme.money
import app.fen.util.formatMoney
import app.fen.util.label
import java.time.LocalDate

/** 明细/搜索共用的日分组头：日期 + 当日支出/收入小计。 */
@Composable
fun DayHeader(
    date: LocalDate,
    expense: Long,
    income: Long,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = date.label(),
            style = MaterialTheme.typography.labelLarge,
            color = Fen.colors.inkSoft,
        )
        Spacer(Modifier.weight(1f))
        if (expense > 0) {
            Text(
                text = "支出 " + formatMoney(expense),
                style = MaterialTheme.typography.labelMedium.money(),
                color = Fen.colors.inkSoft,
            )
        }
        if (expense > 0 && income > 0) {
            Text(
                text = "  ·  ",
                style = MaterialTheme.typography.labelMedium,
                color = Fen.colors.inkFaint,
            )
        }
        if (income > 0) {
            Text(
                text = "收入 " + formatMoney(income),
                style = MaterialTheme.typography.labelMedium.money(),
                color = Fen.colors.inkSoft,
            )
        }
    }
}
