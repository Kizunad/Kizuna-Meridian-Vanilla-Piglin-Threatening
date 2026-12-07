package dev.kizuna.meridian.piglin.fabric;

import static dev.kizuna.meridian.piglin.fabric.PiglinTestBodies.spawn;
import static dev.kizuna.meridian.piglin.fabric.PiglinTestBodies.vanillaDamage;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 金囊在破损、僵尸化、死亡移除这些生命周期节点上的守恒与清理（云端审查 C2 M6、M8、L3、L4、L5），以及剑卷附属的硬依赖。 */
public final class PiglinGoldLifecycleGameTest {
    private static final long GOLD_BALANCE = 9;
    private static final double DESTROY = 100;
    private static final double ITEM_SEARCH_RADIUS = 6;
    private static final String ABDOMEN = "abdomen";
    private static final int NUGGETS_OFFERED = 3;

    @GameTest
    public void brokenPouchRefusesNewGold(GameTestHelper test) {
        // 金囊破了以后金全掉出来，此后不论拾取、易货还是库存服金都不能再存金。
        Piglin piglin = (Piglin) spawn(test, EntityTypes.PIGLIN);
        PiglinGoldFabric.setGold(piglin, GOLD_BALANCE).orElseThrow();
        vanillaDamage(piglin, ABDOMEN, DESTROY);
        test.assertTrue(PiglinGoldFabric.gold(piglin) == 0, "金囊破损后没有清空");
        test.assertFalse(PiglinGoldFabric.addGold(piglin, 0), "破损金囊仍收下易货金锭");
        ItemStack offered = new ItemStack(Items.GOLD_NUGGET, NUGGETS_OFFERED);
        test.assertFalse(PiglinBehaviorFabric.swallowPickedUpGold(piglin, offered), "破损金囊仍吞下拾取的金粒");
        test.assertTrue(offered.getCount() == NUGGETS_OFFERED, "破损金囊吞掉了拾取的金粒");
        piglin.getInventory().setItem(0, new ItemStack(Items.GOLD_NUGGET, NUGGETS_OFFERED));
        test.assertFalse(PiglinBehaviorFabric.swallowGold(piglin), "破损金囊仍从库存服金");
        test.assertTrue(PiglinGoldFabric.gold(piglin) == 0, "破损金囊金量增加");
        test.succeed();
    }

    @GameTest
    public void zombificationDropsPouchGold(GameTestHelper test) {
        // 猪灵僵尸化时金囊随旧身体消失，里面的金按死亡一样落地，不凭空没掉。
        Piglin piglin = (Piglin) spawn(test, EntityTypes.PIGLIN);
        PiglinGoldFabric.setGold(piglin, GOLD_BALANCE).orElseThrow();
        var converted = piglin.convertTo(EntityTypes.ZOMBIFIED_PIGLIN,
                ConversionParams.single(piglin, true /* keepEquipment */, true /* preserveCanPickUpLoot */),
                zombified -> { });
        test.assertTrue(converted != null, "猪灵没有转成僵尸猪灵");
        test.assertTrue(droppedGold(test, converted) == GOLD_BALANCE,
                "僵尸化后金囊里的金没有落地，地上 " + droppedGold(test, converted));
        test.succeed();
    }

    @GameTest
    public void settledDeathIsForgottenAfterRemoval(GameTestHelper test) {
        // 死亡掉金的去重记录只在实体还在时有用，实体移除后要撤掉，表不随死亡数只增不减。
        LivingEntity piglin = spawn(test, EntityTypes.PIGLIN);
        PiglinGoldFabric.setGold(piglin, GOLD_BALANCE).orElseThrow();
        piglin.kill(test.getLevel());
        test.assertTrue(PiglinGoldFabric.remembersSettledDeath(piglin.getUUID()), "死亡掉金没有登记");
        piglin.discard();
        test.runAfterDelay(1, () -> {
            test.assertFalse(PiglinGoldFabric.remembersSettledDeath(piglin.getUUID()),
                    "猪灵移除后死亡掉金记录仍留在表里");
            test.succeed();
        });
    }

    @GameTest
    public void goldStateAdvancesOncePerGameTick(GameTestHelper test) {
        // 拾取入口和 AI 入口在同一刻各调一次行为 tick，见金计时也只能走一刻。
        Piglin piglin = (Piglin) spawn(test, EntityTypes.PIGLIN);
        ItemEntity foreignGold = new ItemEntity(test.getLevel(), piglin.getX(), piglin.getY(), piglin.getZ(),
                new ItemStack(Items.GOLDEN_SWORD));
        test.getLevel().addFreshEntity(foreignGold);
        PiglinBehaviorFabric.tickForTest(piglin);
        test.assertTrue(PiglinBehaviorFabric.isGoldStruck(piglin), "见金没有触发");
        foreignGold.discard();
        // GameTest 回调在这一刻的实体 tick 之后：猪灵自己的 AI 已经走过这一刻，再从拾取、AI 两个入口调都不该再走。
        int[] before = new int[1];
        test.runAfterDelay(1, () -> {
            before[0] = PiglinBehaviorFabric.goldStruckTicks(piglin);
            PiglinBehaviorFabric.tick(piglin);
            PiglinBehaviorFabric.tickScheduled(piglin);
            int extra = before[0] - PiglinBehaviorFabric.goldStruckTicks(piglin);
            test.assertTrue(extra == 0, "同一刻见金计时又多走了 " + extra + " 刻");
        });
        test.runAfterDelay(2, () -> {
            int walked = before[0] - PiglinBehaviorFabric.goldStruckTicks(piglin);
            test.assertTrue(walked == 1, "隔一刻见金计时走了 " + walked + " 刻");
            test.succeed();
        });
    }

    @GameTest
    public void removedPiglinIsNotTicked(GameTestHelper test) {
        // 转化或移除后的猪灵，AI 钩子末尾那次行为 tick 不再推进它的状态。
        Piglin piglin = (Piglin) spawn(test, EntityTypes.PIGLIN);
        ItemEntity foreignGold = new ItemEntity(test.getLevel(), piglin.getX(), piglin.getY(), piglin.getZ(),
                new ItemStack(Items.GOLDEN_SWORD));
        test.getLevel().addFreshEntity(foreignGold);
        PiglinBehaviorFabric.tickForTest(piglin);
        foreignGold.discard();
        piglin.discard();
        test.runAfterDelay(1, () -> {
            int before = PiglinBehaviorFabric.goldStruckTicks(piglin);
            PiglinBehaviorFabric.tickForTest(piglin);
            test.assertTrue(PiglinBehaviorFabric.goldStruckTicks(piglin) == before,
                    "已移除的猪灵仍在推进见金计时");
            test.succeed();
        });
    }

    private static long droppedGold(GameTestHelper test, LivingEntity entity) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class,
                        entity.getBoundingBox().inflate(ITEM_SEARCH_RADIUS),
                        item -> item.getItem().is(Items.GOLD_NUGGET))
                .stream()
                .mapToLong(item -> item.getItem().getCount())
                .sum();
    }

    @GameTest
    public void piglinSwordIsRequiredDependency(GameTestHelper test) {
        // 附属之间一律硬依赖：剑卷战利品不再按「装没装剑卷」分支，猪灵模组直接声明依赖剑卷。
        boolean declared = FabricLoader.getInstance().getModContainer("meridian_piglin").orElseThrow()
                .getMetadata().getDependencies().stream()
                .anyMatch(dependency -> dependency.getKind() == ModDependency.Kind.DEPENDS
                        && dependency.getModId().equals("meridian_piglin_sword"));
        test.assertTrue(declared, "猪灵模组没有把剑卷声明为必需依赖");
        test.succeed();
    }
}
