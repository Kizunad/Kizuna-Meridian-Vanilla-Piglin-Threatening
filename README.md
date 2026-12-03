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
