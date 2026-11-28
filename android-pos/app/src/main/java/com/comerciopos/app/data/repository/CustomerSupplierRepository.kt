package com.comerciopos.app.data.repository

import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.SessionManager
import com.comerciopos.app.database.dao.AuditLogDao
import com.comerciopos.app.database.dao.CustomerDao
import com.comerciopos.app.database.dao.SaleDao
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.dao.SupplierDao
import com.comerciopos.app.database.entity.AuditLogEntity
import com.comerciopos.app.database.entity.CustomerEntity
import com.comerciopos.app.database.entity.SupplierEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class CustomerSupplierRepository @Inject constructor(
    private val customerDao: CustomerDao,
    private val supplierDao: SupplierDao,
    private val saleDao: SaleDao,
    private val auditLogDao: AuditLogDao,
    private val sessionManager: SessionManager,
    private val activeContextHolder: ActiveContextHolder
) {
    fun observeCustomers(): Flow<List<CustomerEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx -> customerDao.observeActive(ctx.companyId) }

    fun observeSuppliers(): Flow<List<SupplierEntity>> =
        activeContextHolder.activeContext.flatMapLatest { ctx -> supplierDao.observeActive(ctx.companyId) }

    fun observeCustomerPurchases(customerId: Long): Flow<List<SaleWithItems>> =
        saleDao.observeByCustomer(customerId)

    suspend fun saveCustomer(customer: CustomerEntity): Result<Long> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (customer.name.trim().isBlank()) {
            return Result.failure(IllegalArgumentException("El nombre del cliente es obligatorio"))
        }
        val clean = customer.copy(
            companyId = ctx.companyId,
            branchId = customer.branchId ?: ctx.branchId,
            name = customer.name.trim(),
            phone = customer.phone.trim(),
            email = customer.email.trim(),
            address = customer.address.trim(),
            notes = customer.notes.trim()
        )
        val id = if (clean.id == 0L) {
            customerDao.insert(clean)
        } else {
            customerDao.update(clean)
            clean.id
        }
        auditLogDao.insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = actor.id,
                username = actor.username,
                action = if (customer.id == 0L) "CUSTOMER_CREATED" else "CUSTOMER_UPDATED",
                module = "CUSTOMERS",
                details = "Cliente: ${clean.name}"
            )
        )
        return Result.success(id)
    }

    suspend fun saveSupplier(supplier: SupplierEntity): Result<Long> {
        val actor = sessionManager.requireUser()
        val ctx = activeContextHolder.current
        if (supplier.businessName.trim().isBlank()) {
            return Result.failure(IllegalArgumentException("El nombre comercial del proveedor es obligatorio"))
        }
        val clean = supplier.copy(
            companyId = ctx.companyId,
            businessName = supplier.businessName.trim(),
            contactName = supplier.contactName.trim(),
            phone = supplier.phone.trim(),
            email = supplier.email.trim(),
            address = supplier.address.trim(),
            suppliedProductsSummary = supplier.suppliedProductsSummary.trim()
        )
        val id = if (clean.id == 0L) {
            supplierDao.insert(clean)
        } else {
            supplierDao.update(clean)
            clean.id
        }
        auditLogDao.insert(
            AuditLogEntity(
                companyId = ctx.companyId,
                branchId = ctx.branchId,
                posTerminalId = ctx.posTerminalId,
                userId = actor.id,
                username = actor.username,
                action = if (supplier.id == 0L) "SUPPLIER_CREATED" else "SUPPLIER_UPDATED",
                module = "SUPPLIERS",
                details = "Proveedor: ${clean.businessName}"
            )
        )
        return Result.success(id)
    }
}
