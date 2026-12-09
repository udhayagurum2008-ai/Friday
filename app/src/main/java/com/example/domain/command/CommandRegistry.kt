package com.example.domain.command

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CommandRegistry @Inject constructor(
    commands: Set<@JvmSuppressWildcards FridayCommand>
) {
    val allCommands: List<FridayCommand> = commands.sortedByDescending { it.priority }

    fun getById(id: String): FridayCommand? = allCommands.firstOrNull { it.id == id }

    fun getByToolName(toolName: String): FridayCommand? =
        allCommands.firstOrNull {
            it.toolDescriptor.name.equals(toolName, ignoreCase = true) ||
                it.id.equals(toolName, ignoreCase = true)
        }

    fun getByCategory(): Map<CommandCategory, List<FridayCommand>> =
        allCommands.groupBy { it.category }

    fun getToolDescriptors(): List<ToolDescriptor> =
        allCommands.map { it.toolDescriptor }
}
