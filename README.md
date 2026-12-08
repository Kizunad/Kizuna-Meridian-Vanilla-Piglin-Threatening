# 原版猪灵 · 服金内容包

猪灵一系（猪灵、猪灵蛮兵；僵尸猪灵归尸修包）挂上身体、接伤害。成年猪灵和成年蛮兵绑定 `meridian_piglin:piglin` 身体模板：沿用 `human:adult` 构型，腹部多一个金囊器官。AI、模型、动画、持物都是原版。P1 实现金囊容量、金量换算、生成道行与金量、持久化、金囊损坏和死亡掉金。

当前是 P1（金囊、金量、生成和死亡守恒）。

## 构建与测试

不需要维护者用的 kz 脚本。装好 JDK 25，把 [Kizuna-Meridian-Mod-Framework](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework) 和本仓克隆到同一个目录，在本仓目录运行：

```sh
python3 ../Kizuna-Meridian-Mod-Framework/scripts/siblings.py
./gradlew test
```

`siblings.py` 克隆缺的兄弟仓，并编好编译时要读的别的仓 JAR。GameTest、客户端验收和提 PR 的约定见[参与开发](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework/blob/main/CONTRIBUTING.md)。

## 功法谱里的立体示范

学会的卷在功法谱里，每式简介下面多一行「示范」，点开是一小段会动的画面：假人把这一式使一遍，标出按哪个键、什么时候出手、够得着多远。本包有示范的式：服金（`swallow_gold`）。

本包各式只认猪灵的身体，玩家的身体学不了，功法谱里现在点不开这段示范；数据留着，等有了这种身体的出身就能看到。

- 数据在 `assets/meridian_piglin/scene_demos/technique/<式名>.json`，每步的字是语言文件里的 `demo.meridian_piglin.<式名>.*`，中英文各一份；格式见界面框架 wiki 的 Scene-Demos。
- 按键写 `$technique_key`，键下面的字写 `$technique_slot`：功法谱放的时候换成这一式所在槽位的键和「第 N 槽」，没装进槽时只写「这一式的槽位」。步骤文字里的 `%s` 也按同样的说法填。
- 出手时刻、距离、冷却是照 `technique_catalog.txtpb` 写的。改了目录里这些数，示范里的时刻和文字要跟着改。
- 假人的动作用 `player_animation` 驱动，播 Kizuna Players Animation 里这一式的动作。
- 本包不依赖界面框架和功法谱；没装它们时这些文件没人读，不影响别的。
