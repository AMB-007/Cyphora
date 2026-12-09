package com.shieldguard.app.domain.usecase

import com.shieldguard.app.domain.model.DeleteReport
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.repository.JunkRepository
import javax.inject.Inject

class DeleteJunkUseCase @Inject constructor(
    private val junkRepository: JunkRepository,
) {
    suspend operator fun invoke(items: List<JunkItem>): DeleteReport =
        junkRepository.deleteSelectedJunk(items)
}
