package com.example.ui.expenses

import androidx.activity.compose.BackHandler
import com.example.ui.util.formatIndianCurrency
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Expense
import com.example.data.repository.TimeBillRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.round

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseListScreen(
    currentUserId: String,
    repository: TimeBillRepository,
    onBack: () -> Unit
) {
    val expensesState = repository.observeExpenses(currentUserId).collectAsState(initial = repository.getCachedExpenses(currentUserId) ?: emptyList())
    var showAddDialog by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }

    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Fuel / Diesel") }
    var amount by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var expenseError by remember { mutableStateOf<String?>(null) }
    var isSavingExpense by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    val topBarContent: @Composable () -> Unit = {
        TopAppBar(
            title = { Text("Expenses Manager", fontWeight = FontWeight.Bold) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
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
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                shape = androidx.compose.foundation.shape.CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Expense")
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
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    isRefreshing = true
                    scope.launch {
                        try {
                            repository.syncDataFromFirestore(currentUserId)
                        } catch (e: Exception) {
                            // ignore
                        }
                        delay(650)
                        isRefreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                val expensesList = expensesState.value
                if (expensesList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 32.dp, vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                modifier = Modifier.size(68.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.ReceiptLong,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "No Expenses Yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "No business expenses recorded yet.\nTap the + button below to add diesel, repair, or maintenance expenses.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp + padding.calculateBottomPadding())
                    ) {
                        items(expensesList.size) { index ->
                            val expense = expensesList[index]
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(expense.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text("Category: ${expense.category} • ${expense.date}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (expense.description.isNotEmpty()) {
                                            Text(expense.description, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    Text("-₹${formatIndianCurrency(expense.amount)}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = androidx.compose.ui.graphics.Color(0xFFDC2626))
                                }
                                if (index < expensesList.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 0.8.dp,
                                        color = androidx.compose.ui.graphics.Color.LightGray.copy(alpha = 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAddDialog) {
            val isNameError = expenseError != null && name.isBlank()
            val amtVal = amount.toDoubleOrNull() ?: 0.0
            val isAmountError = expenseError != null && amtVal <= 0.0

            AlertDialog(
                onDismissRequest = { 
                    showAddDialog = false 
                    expenseError = null
                },
                title = { Text("Add Business Expense", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { 
                                name = it
                                expenseError = null
                            },
                            label = { Text("Expense Name * (e.g. Diesel)") },
                            singleLine = true,
                            isError = isNameError,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = category,
                            onValueChange = { category = it },
                            label = { Text("Category (Fuel, Repair, Maintenance)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = amount,
                            onValueChange = { 
                                amount = it
                                expenseError = null
                            },
                            label = { Text("Amount (₹) *") },
                            singleLine = true,
                            isError = isAmountError,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text("Description") },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val amt = round(amount.toDoubleOrNull() ?: 0.0)
                            if (name.isBlank()) {
                                expenseError = "Expense name is required *"
                                return@Button
                            }
                            if (amt <= 0) {
                                expenseError = "Valid amount greater than ₹0 is required *"
                                return@Button
                            }
                            isSavingExpense = true
                            scope.launch {
                                val currentDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                                val expId = com.example.ui.util.BackendIdGenerator.generateExpenseId(category.trim(), amt, currentDateStr)
                                val expense = Expense(
                                    expenseId = expId,
                                    userId = currentUserId,
                                    name = name.trim(),
                                    category = category.trim(),
                                    amount = amt,
                                    date = currentDateStr,
                                    description = description.trim()
                                )
                                repository.saveExpense(expense)
                                name = ""
                                amount = ""
                                description = ""
                                expenseError = null
                                isSavingExpense = false
                                showAddDialog = false
                            }
                        },
                        enabled = !isSavingExpense,
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        if (isSavingExpense) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Save Expense")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { 
                            showAddDialog = false 
                            expenseError = null
                        },
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}
