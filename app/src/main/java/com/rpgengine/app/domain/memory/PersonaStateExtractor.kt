package com.rpgengine.app.domain.memory

data class PersonaSnapshot(
    val characterName: String,
    val currentScene: String,
    val playerName: String = ""
)

object PersonaStateExtractor {
    fun title(message: String): String {
        val persona = extract(message)
        return if (persona.characterName.isNotBlank()) {
            listOf(persona.characterName, persona.playerName).filter(String::isNotBlank).joinToString(" · ").take(40)
        } else message.lineSequence().first().take(24)
    }

    private val sections = Regex("""[【\[]([^】\]\n]{1,18})[】\]]""")
    private val name = Regex("""(?:姓名|名字|名称)\s*[：:]\s*([^\s\\，,。；;【\[]{1,36})""")

    fun extract(preset: String): PersonaSnapshot {
        val headers = sections.findAll(preset).toList()
        fun field(vararg titles: String): String {
            val index = headers.indexOfFirst { it.groupValues[1].trim() in titles }
            if (index < 0) return ""
            return preset.substring(headers[index].range.last + 1,
                headers.getOrNull(index + 1)?.range?.first ?: preset.length).trim('\\', ' ', '\r', '\n')
        }
        fun readName(section: String) = name.find(section)?.groupValues?.get(1).orEmpty()
        return PersonaSnapshot(
            characterName = readName(field("你的人设", "你的设定", "你扮演的角色", "你的角色", "AI角色", "你")),
            currentScene = field("当前场景", "开场", "场景", "开场场景"),
            playerName = readName(field("我的人设", "我的设定", "我的角色", "玩家", "我"))
        )
    }
}
