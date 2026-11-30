package dev.livin.nammaoorufood.owner.ui

import androidx.compose.runtime.Composable
import dev.livin.nammaoorufood.network.OwnerSalesReportDto

@Composable
internal expect fun SalesReportPdfShareButton(report: OwnerSalesReportDto)
