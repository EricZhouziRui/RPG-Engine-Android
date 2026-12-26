package com.rpgengine.app.domain.memory

internal object Milestones {
    private val effect = Regex("决定|出发|进来吧|答应|约定|承诺|失约|保证|拒绝|不再|改为|更正|得知|发现|坦白|透露|揭开|秘密|真相|交给|归还|丢失|搬到|离开|抵达|带走|重逢|和解|决裂|原谅|信任|受伤|求助|失踪|救下|辞职|入职|放弃|选择|改变|身份|来历|亲属|约好|过敏|确定|计划|完成|取消|找到|问题解决")
    private val filler = Regex("^(?:双方|两人|他们|用户|角色|玩家|彼此|简单|继续|日常|互相|互相问好|进行|打了个|打了|打|互致|闲聊|寒暄|聊天|问候|问好|招呼|点点头|点头|笑了笑|喝水|喝了口水|你好|您好|早安|晚安|好的?|嗯|谢谢|收到|继续|在吗|再见|没有|暂无|无|重要|新增|实质|变化|事件|进展|剧情|节点|信息|可用|摘要|[，、！!？?\\s。…])+$")
    fun matters(text: String) = effect.containsMatchIn(text)
    fun trivial(text: String) = text.isBlank() || filler.matches(text.take(150))
    fun clean(text: String) = text.split(Regex("[。；\\n]")).map(String::trim)
        .filterNot(::trivial).distinct().joinToString("。").take(800)
}
