package dev.kizuna.meridian.piglin.fabric;

import dev.kizuna.meridian.technique.fabric.TechniqueFabric;
import dev.kizuna.meridian.technique.fabric.world.TechniqueExploitScope;
import dev.kizuna.meridian.technique.fabric.world.TechniquePlacementScope;
import dev.kizuna.meridian.technique.fabric.world.TechniqueSettleFeel;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 第③批（TWIST-WIRING）：服金诀写了却没生效的三式各一条。
 * 金钱镖截击、吞宝接续是仓里的结算代码（目录上没有打击算子可写）；点金只补了落点数据。
 * 主线上跑，这几条全红。
 */
public final class PiglinTwistGameTest {
    private static final int TIMEOUT = 80;
    private static final int SEPARATION = 2;
    private static final int LANE = 4;
    /** 对手出点金：起手 600 毫秒，隔 3 刻还在起手里。 */
    private static final String WINDUP_FORM = "midas_touch";
    private static final int IN_WINDUP = 3;
    /** 点金 600 毫秒出掌，再等几刻落定。 */
    private static final int PALM_TICKS = 22;
    private static final double NEAR = 1;
    private static final double BELOW_FEET = -0.5;
    private static final double LAME_ARMS = 0.3;
    private static final Set<UUID> LAME = ConcurrentHashMap.newKeySet();
    private static boolean listening;

    @GameTest(maxTicks = TIMEOUT)
    public void coinDartInterceptsAWindUp(GameTestHelper test) {
        // 截击：对手正在起手，金粒打中，它那一式当场断掉、响截击声。
        Piglin caster = GoldFormsGameTest.practitioner(test);
        Piglin opponent = GoldFormsGameTest.practitioner(test);
        face(caster, opponent, 0);
        opponent.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, caster);
        GoldFormsGameTest.accepted(test, opponent, WINDUP_FORM);
        test.runAfterDelay(IN_WINDUP, () -> {
            test.assertTrue("WINDUP".equals(window(opponent)), "对手此刻不在起手：" + window(opponent));
            List<String> heard = new CopyOnWriteArrayList<>();
            try (var ignored = TechniqueSettleFeel.listen((name, at) -> {
                if (at.distanceTo(opponent.position()) < NEAR) {
                    heard.add(name);
                }
            })) {
                GoldAttacks.dart(caster, test.getLevel());
            }
            test.assertTrue(heard.contains("intercept"), "金钱镖没响截击：" + heard);
            test.assertTrue(window(opponent).isEmpty(), "截击：对手那一式没断 " + window(opponent));
            test.succeed();
        });
    }

    @GameTest(maxTicks = TIMEOUT)
    public void devourWrestsAToolOnlyFromAHurtArm(GameTestHelper test) {
        // 接续：手臂已伤的那个，手里的金剑被夺走；手臂完好的那个，金剑还在手里，这一抓落空。
        Piglin thief = GoldFormsGameTest.practitioner(test);
        Piglin other = GoldFormsGameTest.practitioner(test);
        Piglin hurt = GoldFormsGameTest.inFront(test, thief);
        Piglin sound = GoldFormsGameTest.inFront(test, other);
        hurt.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLDEN_SWORD));
        sound.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLDEN_SWORD));
        lameArm(hurt);
        var held = ConcurrentHashMap.<UUID>newKeySet();
        try (var ignored = TechniqueExploitScope.listen((entity, exploit) -> held.add(entity.getUUID()))) {
            test.assertTrue(GoldAttacks.takeGold(thief, hurt), "接续：手臂已伤，金剑没夺下来");
            test.assertTrue(!GoldAttacks.takeGold(other, sound), "接续：手臂完好，金剑也被夺了");
        } finally {
            LAME.remove(hurt.getUUID());
        }
        test.assertTrue(hurt.getMainHandItem().isEmpty(), "夺下的金剑还在手里");
        test.assertTrue(sound.getMainHandItem().is(Items.GOLDEN_SWORD), "手臂完好的手里没了金剑");
        test.assertTrue(held.contains(hurt.getUUID()) && !held.contains(sound.getUUID()),
                "接续只该在手臂已伤的那个身上成立：" + held);
        test.succeed();
    }

    @GameTest(maxTicks = TIMEOUT)
    public void midasTouchGildsWhereThePalmLands(GameTestHelper test) {
        // 落点：低头一掌落在手臂上，点的是那只手里的兵器；平视一掌落在胸口，点的是胸甲，兵器不动。
        // 臂这一组左右两侧都算，落在哪一侧是随机的：靶子两只手都拿铁剑，点中哪只都算。
        Piglin low = GoldFormsGameTest.practitioner(test);
        Piglin level = GoldFormsGameTest.practitioner(test);
        Piglin armed = target(test, low, 0);
        Piglin plated = target(test, level, LANE);
        // 低头看对方脚下半格（比看胸口那条线低 30° 上下，过 20° 的门槛）；平视照落点判定的躯干中心那条线看。
        low.lookAt(EntityAnchorArgument.Anchor.EYES, armed.position().add(0, BELOW_FEET, 0));
        level.lookAt(EntityAnchorArgument.Anchor.EYES,
                TechniquePlacementScope.gazePoint(level, plated, TechniquePlacementScope.Lean.LEVEL));
        // 躯干组里落到哪个部位还要抽签，抽到胸甲盖不住的地方就点不到甲；照主线点金掌那条固定抽签，只测分组。
        plated.addTag(GoldFormsGameTest.PALM_CHEST_TARGET);
        GoldFormsGameTest.accepted(test, low, "midas_touch");
        GoldFormsGameTest.accepted(test, level, "midas_touch");
        test.runAfterDelay(PALM_TICKS, () -> {
            test.assertTrue(marked(armed, EquipmentSlot.MAINHAND) || marked(armed, EquipmentSlot.OFFHAND),
                    "落点：低头一掌没点到手里的铁剑");
            test.assertTrue(marked(plated, EquipmentSlot.CHEST), "落点：平视一掌没点到胸甲");
            test.assertTrue(!marked(plated, EquipmentSlot.MAINHAND) && !marked(plated, EquipmentSlot.OFFHAND),
                    "落点：平视一掌点到了兵器");
            test.succeed();
        });
    }

    /** 记这个人手臂已伤（臂能力比报在门槛以下）；测试结束各自清掉。 */
    static void lameArm(LivingEntity entity) {
        // 只登记一次监听，名单里的人报伤。
        if (!listening) {
            listening = true;
            TechniqueExploitScope.ARM_CAPABILITY.register(candidate ->
                    LAME.contains(candidate.getUUID()) ? OptionalDouble.of(LAME_ARMS) : OptionalDouble.empty());
        }
        LAME.add(entity.getUUID());
    }

    private static Piglin target(GameTestHelper test, Piglin caster, int east) {
        // 披铁甲、两手各拿一把铁剑的靶子，站在施放者正前方；两组隔开一条道。
        caster.setPos(caster.position().add(east, 0, 0));
        Piglin target = GoldFormsGameTest.inFront(test, caster);
        target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        target.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        target.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.IRON_SWORD));
        return target;
    }

    private static void face(Piglin caster, Piglin target, int east) {
        // 两人面对面隔两格，施放者盯着对方眼睛。
        target.setPos(caster.position().add(east, 0, SEPARATION));
        caster.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
        caster.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
        target.lookAt(EntityAnchorArgument.Anchor.EYES, caster.getEyePosition());
    }

    private static boolean marked(LivingEntity target, EquipmentSlot slot) {
        // 点金的效果还在，而且这一格就是被点的那件。
        return target.hasEffect(MidasTouch.EFFECT) && ((MidasEquipment) target).meridianPiglin$matches(slot);
    }

    private static String window(LivingEntity entity) {
        // 此刻在起手（WINDUP）、收招（RECOVERY）还是都不在（NONE）；没在出式是空串。
        return TechniqueFabric.service().castWindow(entity.getUUID())
                .map(window -> window.window().name()).orElse("");
    }
}
