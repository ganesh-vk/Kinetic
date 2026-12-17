package app.kinetic.workout.data.repository

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.data.local.dao.ExerciseDao
import app.kinetic.workout.data.local.dao.WorkoutTemplateDao
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.data.planshare.KineticTemplateShareCodec
import app.kinetic.workout.data.planshare.TemplateShareDecodeResult
import app.kinetic.workout.data.planshare.toDomain
import app.kinetic.workout.data.planshare.toPlanShareExercise
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.repository.TemplateImportPreview
import app.kinetic.workout.domain.repository.TemplateTransferRepository
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import kotlinx.coroutines.CancellationException
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val MAX_TRANSFER_NAME_LENGTH = 200

class TemplateTransferRepositoryImpl(
    private val database: KineticDatabase,
    private val templateDao: WorkoutTemplateDao,
    private val exerciseDao: ExerciseDao,
    private val writeCoordinator: UserDataWriteCoordinator,
) : TemplateTransferRepository {
    override fun export(template: WorkoutTemplate): AppResult<String> =
        runCatching { KineticTemplateShareCodec.encode(template) }
            .fold({ AppResult.Success(it) }, { AppResult.Error(DomainError.StorageError) })

    override suspend fun preview(contents: String): AppResult<TemplateImportPreview> {
        val share = (KineticTemplateShareCodec.decode(contents) as? TemplateShareDecodeResult.Success)?.share
            ?: return AppResult.Error(DomainError.TemplateError.InvalidName)
        return try {
            val names = templateDao.getTemplateNames()
            AppResult.Success(TemplateImportPreview(
                name = share.template.name,
                exerciseNames = share.template.exercises.map { item ->
                    share.exercises.first { it.id == item.exerciseId }.name
                },
                importedName = uniqueImportedName(share.template.name, names),
                source = contents,
            ))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            AppResult.Error(DomainError.StorageError)
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun import(preview: TemplateImportPreview): AppResult<String> {
        val share = (KineticTemplateShareCodec.decode(preview.source) as? TemplateShareDecodeResult.Success)?.share
            ?: return AppResult.Error(DomainError.TemplateError.InvalidName)
        return try {
            val name = writeCoordinator.withWrite {
                database.useWriterConnection { connection ->
                    connection.immediateTransaction {
                        if (templateDao.getTemplateNames().any { it.equals(preview.importedName, ignoreCase = true) }) {
                            return@immediateTransaction null
                        }
                        val existing = exerciseDao.getExercisesSnapshot().map { it.toDomain() }
                        val occupiedNames = existing.mapTo(mutableListOf()) { it.name }
                        val resolved = share.exercises.associate { source ->
                            val match = existing.firstOrNull { it.toPlanShareExercise().copy(id = source.id) == source }
                            val exercise = if (match != null) match else {
                                val name = uniqueImportedName(source.name, occupiedNames)
                                occupiedNames += name
                                var id: String
                                do { id = Uuid.random().toString() } while (exerciseDao.getExerciseById(id) != null)
                                val imported = source.copy(name = name).toDomain(idOverride = id)
                                exerciseDao.insertExercise(imported.toEntity())
                                imported
                            }
                            source.id to exercise
                        }
                        val importedName = preview.importedName
                        val template = share.template.copy(name = importedName).toDomain(
                            resolved, idOverride = Uuid.random().toString(),
                        )
                        templateDao.insertTemplateWithExercises(
                            template.toEntity(),
                            template.exercises.map { it.toEntity(template.id) },
                            template.exercises.flatMap { item ->
                                item.setTargets.map { it.toEntity(template.id, item.order) }
                            },
                        )
                        importedName
                    }
                }
            }
            if (name == null) AppResult.Error(DomainError.TemplateError.AlreadyExists) else AppResult.Success(name)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            AppResult.Error(DomainError.StorageError)
        }
    }
}

private fun uniqueImportedName(source: String, occupied: List<String>): String {
    if (occupied.none { it.trim().equals(source.trim(), ignoreCase = true) }) return source.trim()
    var suffix = 1
    var candidate: String
    do {
        val ending = " (Imported${if (suffix == 1) "" else " $suffix"})"
        candidate = source.trim().take(MAX_TRANSFER_NAME_LENGTH - ending.length) + ending
        suffix++
    } while (occupied.any { it.trim().equals(candidate, ignoreCase = true) })
    return candidate
}
