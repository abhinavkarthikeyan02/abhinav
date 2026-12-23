package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexusDatabase
import com.example.data.model.AppResult
import com.example.data.model.UserRole
import com.example.data.repository.NexusRepository
import com.example.security.PasswordHasher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage1AuthAndDbTest {
    private lateinit var db: NexusDatabase
    private lateinit var repo: NexusRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NexusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = NexusRepository(db.nexusDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `password hashing uses unique random salts and verifies accurately`() {
        val h1 = PasswordHasher.hashPassword("SecurePass#2026")
        val h2 = PasswordHasher.hashPassword("SecurePass#2026")
        assertNotEquals("Each hash must have its own random salt", h1.saltHex, h2.saltHex)
        assertNotEquals("Salted hashes must differ for identical passwords", h1.hashHex, h2.hashHex)
        assertTrue(PasswordHasher.verifyPassword("SecurePass#2026", h1.saltHex, h1.hashHex))
        assertFalse(PasswordHasher.verifyPassword("WrongPass", h1.saltHex, h1.hashHex))
    }

    @Test
    fun `first launch has no admin and blocks duplicate setup`() = runTest {
        assertFalse(repo.hasAdminAccount())
        val first = repo.setupInitialAdmin("rootadmin", "Exam Admin", "StrongPass99", "StrongPass99")
        assertTrue(first is AppResult.Success)
        assertTrue(repo.hasAdminAccount())

        val duplicate = repo.setupInitialAdmin("secondadmin", "Second", "StrongPass99", "StrongPass99")
        assertTrue(duplicate is AppResult.Error)
    }

    @Test
    fun `admin manages roles and enforces rbac and deactivation`() = runTest {
        val admin = (repo.setupInitialAdmin("admin", "Coordinator", "AdminPass1!", "AdminPass1!") as AppResult.Success).value
        val teacher = (repo.createUserAccount(admin, "teacher1", "Ms. Patel", UserRole.TEACHER, "teach123") as AppResult.Success).value
        val student = (repo.createUserAccount(admin, "student1", "Aarav Rao", UserRole.STUDENT, "stud1234") as AppResult.Success).value

        val teacherAuth = (repo.authenticateLocal("teacher1", "teach123") as AppResult.Success).value
        val studentAuth = (repo.authenticateLocal("student1", "stud1234") as AppResult.Success).value

        // Only Admin can create accounts
        val teacherCreate = repo.createUserAccount(teacherAuth, "s2", "Blocked", UserRole.STUDENT, "pass1234")
        assertTrue(teacherCreate is AppResult.Error)

        // Only Admin and Teacher can create questions
        val studentQuestion = repo.saveQuestion(
            actor = studentAuth,
            prompt = "Should fail?",
            options = listOf("A", "B", "C", "D"),
            correctOptionIndex = 0,
        )
        assertTrue(studentQuestion is AppResult.Error)

        // Teacher can create questions
        val teacherQuestion = repo.saveQuestion(
            actor = teacherAuth,
            prompt = "What is 2 + 2?",
            options = listOf("3", "4", "5", "6"),
            correctOptionIndex = 1,
        )
        assertTrue(teacherQuestion is AppResult.Success)

        // Deactivated student cannot log in
        repo.setUserActive(admin, student.id, false)
        val blockedLogin = repo.authenticateLocal("student1", "stud1234")
        assertTrue(blockedLogin is AppResult.Error)

        // Verify password reset works
        repo.setUserActive(admin, student.id, true)
        assertTrue(repo.resetUserPassword(admin, student.id, "newPass99") is AppResult.Success)
        assertTrue(repo.authenticateLocal("student1", "stud1234") is AppResult.Error)
        assertTrue(repo.authenticateLocal("student1", "newPass99") is AppResult.Success)
        assertEquals(UserRole.TEACHER.name, teacher.role)
    }

    @Test
    fun `configured ece admin preset initializes fresh db and upgrades existing admin`() = runTest {
        // Fresh install path
        val seeded = repo.ensureConfiguredAdmin()
        assertEquals("ece admin", seeded.username)
        assertEquals("ECE admin", seeded.displayName)
        assertEquals(UserRole.ADMIN, seeded.role)
        assertTrue(repo.authenticateLocal("ECE admin", "1234567890") is AppResult.Success)
        assertTrue(repo.authenticateLocal("ece admin", "1234567890") is AppResult.Success)
        assertTrue(repo.authenticateLocal("  ECE   Admin  ", "1234567890") is AppResult.Success)
        assertTrue(repo.authenticateLocal("ECE admin", "wrongpass") is AppResult.Error)

        // Upgrade path on an existing DB with a prior admin account
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val upgradeDb = Room.inMemoryDatabaseBuilder(ctx, NexusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val upgradeRepo = NexusRepository(upgradeDb.nexusDao())
            val oldAdmin = (upgradeRepo.setupInitialAdmin("admin", "Old Admin", "OldPass123", "OldPass123") as AppResult.Success).value
            val upgraded = upgradeRepo.ensureConfiguredAdmin()
            assertEquals("Existing admin ID should be preserved", oldAdmin.id, upgraded.id)
            assertEquals("ece admin", upgraded.username)
            assertTrue(upgradeRepo.authenticateLocal("admin", "OldPass123") is AppResult.Error)
            assertTrue(upgradeRepo.authenticateLocal("ECE admin", "1234567890") is AppResult.Success)
        } finally {
            upgradeDb.close()
        }
    }
}
