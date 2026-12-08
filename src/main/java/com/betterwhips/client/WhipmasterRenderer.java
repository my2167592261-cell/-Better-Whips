package com.betterwhips.client;

import com.betterwhips.castlevania.CastlevaniaWhipKind;
import com.betterwhips.castlevania.CastlevaniaWhipMotion;
import org.joml.Quaternionf;
import net.minecraft.world.entity.HumanoidArm;
import com.betterwhips.registry.ModItems;
import com.betterwhips.village.WhipmasterVillage;
import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Renders the authored BB model only for the registered profession. Other villagers keep vanilla renderers. */
public final class WhipmasterRenderer extends MobRenderer<Villager, WhipmasterRenderer.Model> {
    private static final ResourceLocation TEXTURE = new ResourceLocation("better_whips", "textures/entity/whipmaster.png");
    private static WhipmasterRenderer renderer;
    private WhipmasterRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), .5F);
        addLayer(new RenderLayer<Villager, Model>(this) {
            @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, Villager villager,
                    float limbSwing, float limbAmount, float partial, float age, float yaw, float pitch) {
                if (getParentModel().drawn)
                    getParentModel().renderWeapon(pose, buffers, light);
            }
        });
    }
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        renderer = new WhipmasterRenderer(event.getContext());
    }
    public static void onRender(RenderLivingEvent.Pre<?, ?> event) {
        if (renderer == null || !(event.getRenderer() instanceof VillagerRenderer)
                || !(event.getEntity() instanceof Villager villager) || !WhipmasterVillage.isWhipmaster(villager)) return;
        event.setCanceled(true);
        float partial = event.getPartialTick();
        Vec3 aim=CastlevaniaWhipClient.npcAim(villager);
        float oldBody=villager.yBodyRot,oldBodyO=villager.yBodyRotO;
        float oldHead=villager.yHeadRot,oldHeadO=villager.yHeadRotO;
        try {
            if(aim!=null){float yaw=(float)Math.toDegrees(Math.atan2(-aim.x,aim.z));villager.yBodyRot=villager.yBodyRotO=yaw;villager.yHeadRot=villager.yHeadRotO=yaw;}
            renderer.render(villager, Mth.rotLerp(partial, villager.yBodyRotO, villager.yBodyRot), partial,
                    event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
        } finally {villager.yBodyRot=oldBody;villager.yBodyRotO=oldBodyO;villager.yHeadRot=oldHead;villager.yHeadRotO=oldHeadO;}
    }
    @Override public ResourceLocation getTextureLocation(Villager v) { return TEXTURE; }
    @Override protected void scale(Villager v, PoseStack pose, float partial) {
        float scale = v.isBaby() ? .46875F : .9375F;
        pose.scale(scale, scale, scale);
        shadowRadius = v.isBaby() ? .25F : .5F;
    }
    static final class Model extends EntityModel<Villager> {
        private record Cube(String name, List<WhipBlockbenchCube.McQuad> quads) {}
        private record Bone(String name, float[] pivot, float[] rotation, List<Bone> bones, List<Cube> cubes) {}
        private final List<Bone> roots;
        private final List<Cube> combatHands = new ArrayList<>();
        private float headYaw, headPitch, gait, gaitAmount;
        private boolean drawn;
        private boolean rightHand;
        private CastlevaniaWhipMotion.Pose whipPose;
        private Vec3 entityOrigin,forward,right,palm,axis,armDirection;
        private static final double MODEL_SCALE=.9375;
        private Vec3 localVector(Vec3 world){return new Vec3(-world.dot(right),world.y,-world.dot(forward)).scale(1/MODEL_SCALE);}
        private Vec3 localPoint(Vec3 world){return localVector(world.subtract(entityOrigin));}
        private Vec3 worldPoint(Vec3 local){return entityOrigin.add(right.scale(-local.x*MODEL_SCALE)).add(0,local.y*MODEL_SCALE,0).add(forward.scale(-local.z*MODEL_SCALE));}
        Model() { super(RenderType::entityCutoutNoCull); roots = load(); }
        private static float[] vec(JsonObject o, String key) {
            float[] result = new float[3];
            if (o.has(key)) for (int i=0;i<3;i++) result[i]=o.getAsJsonArray(key).get(i).getAsFloat();
            return result;
        }
        private static boolean exported(JsonObject o) { return !o.has("export") || o.get("export").getAsBoolean(); }
        // Blockbench inflate expands the actual cuboid, not its UV rectangle.
        // Without it the jacket and base body have coplanar side faces (z-fighting).
        private static List<WhipBlockbenchCube.McQuad> authoredCube(JsonObject cube) {
            float inflate=cube.has("inflate")?cube.get("inflate").getAsFloat():0F;
            if(inflate==0F)return WhipBlockbenchCube.readMc(cube,new float[3],128,128);
            JsonObject expanded=cube.deepCopy();
            for(int i=0;i<3;i++) {
                JsonArray from=expanded.getAsJsonArray("from"),to=expanded.getAsJsonArray("to");
                from.set(i,new JsonPrimitive(from.get(i).getAsFloat()-inflate));
                to.set(i,new JsonPrimitive(to.get(i).getAsFloat()+inflate));
            }
            return WhipBlockbenchCube.readMc(expanded,new float[3],128,128);
        }
        private List<Bone> load() {
            try (var in = Model.class.getResourceAsStream("/assets/better_whips/models/entity/whipmaster.bbmodel")) {
                JsonObject doc=JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in), StandardCharsets.UTF_8)).getAsJsonObject();
                Map<String,JsonObject> groups=new HashMap<>(), cubes=new HashMap<>();
                for(JsonElement e:doc.getAsJsonArray("groups")) {JsonObject o=e.getAsJsonObject();groups.put(o.get("uuid").getAsString(),o);}
                for(JsonElement e:doc.getAsJsonArray("elements")) {JsonObject o=e.getAsJsonObject();cubes.put(o.get("uuid").getAsString(),o);}
                // Split the original folded forearm into two 4x4x4 hands, preserving its UVs.
                for (JsonObject c : cubes.values()) if (c.get("name").getAsString().equals("arms 3")) {
                    for (int side : new int[]{-1,1}) {
                        JsonObject hand=c.deepCopy();
                        hand.remove("rotation");
                        hand.add("from",JsonParser.parseString(side<0?"[-8,11,-3]":"[4,11,-3]"));
                        hand.add("to",JsonParser.parseString(side<0?"[-4,15,1]":"[8,15,1]"));
                        for (var entry : hand.getAsJsonObject("faces").entrySet()) {
                            JsonArray uv=entry.getValue().getAsJsonObject().getAsJsonArray("uv");
                            float a=uv.get(0).getAsFloat(), b=uv.get(2).getAsFloat();
                            if(Math.abs(b-a)>4.01F){float mid=(a+b)*.5F;if(side<0)uv.set(2,new JsonPrimitive(mid));else uv.set(0,new JsonPrimitive(mid));}
                        }
                        combatHands.add(new Cube(side<0?"arms 1":"arms 2",WhipBlockbenchCube.readMc(hand,new float[3],128,128)));
                    }
                }
                List<Bone> result=new ArrayList<>();
                for(JsonElement e:doc.getAsJsonArray("outliner")) {Bone b=bone(e.getAsJsonObject(),groups,cubes);if(b!=null)result.add(b);}
                return List.copyOf(result);
            } catch(Exception e) { throw new IllegalStateException("Whipmaster BB model",e); }
        }
        private static Bone bone(JsonObject node,Map<String,JsonObject> groups,Map<String,JsonObject> cubes) {
            JsonObject group=groups.get(node.get("uuid").getAsString());
            if(group==null||!exported(group))return null;
            List<Bone> children=new ArrayList<>(); List<Cube> parts=new ArrayList<>();
            for(JsonElement n:node.getAsJsonArray("children")) {
                if(n.isJsonObject()) {Bone child=bone(n.getAsJsonObject(),groups,cubes);if(child!=null)children.add(child);}
                else {JsonObject c=cubes.get(n.getAsString());if(c!=null&&exported(c))parts.add(new Cube(c.get("name").getAsString(),authoredCube(c)));}
            }
            return new Bone(group.get("name").getAsString(),vec(group,"origin"),vec(group,"rotation"),children,parts);
        }
        @Override public void setupAnim(Villager v,float limb,float amount,float age,float yaw,float pitch) {
            headYaw=yaw;headPitch=pitch;gait=limb;gaitAmount=amount;
            float partial=net.minecraft.client.Minecraft.getInstance().getFrameTime();
            whipPose=CastlevaniaWhipClient.npcPose(v,partial);
            drawn=whipPose!=null&&(v.getMainHandItem().is(ModItems.CASTLEVANIA_LEATHER.get())||CastlevaniaWhipClient.npcAim(v)!=null);
            rightHand=v.getMainArm()==HumanoidArm.RIGHT;
            entityOrigin=new Vec3(Mth.lerp(partial,v.xo,v.getX()),Mth.lerp(partial,v.yo,v.getY()),Mth.lerp(partial,v.zo,v.getZ()));
            forward=Vec3.directionFromRotation(0,Mth.rotLerp(partial,v.yBodyRotO,v.yBodyRot));right=forward.cross(new Vec3(0,1,0)).normalize();
            if(drawn){
                Vec3 shoulder=new Vec3((rightHand?-6:6)/16.0,21/16.0,-1/16.0);
                armDirection=localPoint(whipPose.palm()).subtract(shoulder).normalize();
                if(armDirection.lengthSqr()<1e-8)armDirection=new Vec3(0,-1,0);
                palm=shoulder.add(armDirection.scale(9.5/16.0));
                axis=localVector(whipPose.axis()).normalize();
            }
            if(v.getUnhappyCounter()>0){headYaw=22.0F*Mth.sin(age*.45F);headPitch=15.0F;}
        }
        @Override public void renderToBuffer(PoseStack pose,VertexConsumer out,int light,int overlay,float r,float g,float b,float alpha) {
            pose.pushPose(); toBB(pose);
            for(Bone root:roots) draw(root,pose,out,light,overlay,r,g,b,alpha);
            pose.popPose();
        }
        // Vanilla mob model Y points down, authored Blockbench world Y points up.
        private static void toBB(PoseStack pose) { pose.translate(0,1.5,0);pose.scale(1,-1,1); }
        private void draw(Bone bone,PoseStack pose,VertexConsumer out,int light,int overlay,float r,float g,float b,float alpha) {
            if(drawn && bone.name.equals("coiled_whip"))return;
            if(drawn && bone.name.equals("arms")) {drawArms(bone,pose,out,light,overlay,r,g,b,alpha);return;}
            pose.pushPose();float[] p=bone.pivot, rot=bone.rotation;
            pose.translate(p[0]/16F,p[1]/16F,p[2]/16F);
            if(bone.name.equals("head")){pose.mulPose(Axis.YP.rotationDegrees(headYaw));pose.mulPose(Axis.XP.rotationDegrees(-headPitch));}
            if(bone.name.equals("right_leg"))pose.mulPose(Axis.XP.rotation(-Mth.cos(gait*.6662F)*1.4F*gaitAmount*.5F));
            if(bone.name.equals("left_leg"))pose.mulPose(Axis.XP.rotation(-Mth.cos(gait*.6662F+Mth.PI)*1.4F*gaitAmount*.5F));
            pose.mulPose(Axis.ZP.rotationDegrees(rot[2]));pose.mulPose(Axis.YP.rotationDegrees(rot[1]));pose.mulPose(Axis.XP.rotationDegrees(rot[0]));
            pose.translate(-p[0]/16F,-p[1]/16F,-p[2]/16F);
            for(Cube c:bone.cubes)for(var q:c.quads) {
                var mat=pose.last();
                for(int i=0;i<4;i++){float[] xyz=q.corners()[i],uv=q.uv()[i];out.vertex(mat.pose(),xyz[0],xyz[1],xyz[2]).color(r,g,b,alpha).uv(uv[0],uv[1]).overlayCoords(overlay).uv2(light).normal(mat.normal(),q.nx(),q.ny(),q.nz()).endVertex();}
            }
            for(Bone child:bone.bones)draw(child,pose,out,light,overlay,r,g,b,alpha);
            pose.popPose();
        }
        // The authored idle arms are folded and joined by the central cube.
        // During combat separate them and drive the weapon hand from the very same
        // palm trajectory used by the physics solver (not a second animation).
        // Keep the authored arm length; correct the rendered lash socket as for players.
        private void drawArms(Bone bone,PoseStack pose,VertexConsumer out,int light,int overlay,float r,float g,float b,float alpha){
            for(Cube c:bone.cubes){
                boolean isRight=c.name.equals("arms 1");
                if(!isRight&&!c.name.equals("arms 2"))continue;
                boolean weapon=isRight==rightHand;
                Vec3 shoulder=new Vec3((isRight?-6:6)/16.0,21/16.0,-1/16.0);
                pose.pushPose();pose.translate(shoulder.x,shoulder.y,shoulder.z);
                if(weapon){
                    pose.mulPose(new Quaternionf().rotationTo(0,-1,0,(float)armDirection.x,(float)armDirection.y,(float)armDirection.z));
                }else{pose.mulPose(Axis.XP.rotation(-Mth.cos(gait*.6662F)*.65F*gaitAmount));}
                pose.translate(-shoulder.x,-shoulder.y,-shoulder.z);
                List<WhipBlockbenchCube.McQuad> armQuads=new ArrayList<>(c.quads);
                for(Cube hand:combatHands)if(hand.name.equals(c.name))armQuads.addAll(hand.quads);
                for(var q:armQuads){var mat=pose.last();for(int i=0;i<4;i++){float[] xyz=q.corners()[i],uv=q.uv()[i];out.vertex(mat.pose(),xyz[0],xyz[1],xyz[2]).color(r,g,b,alpha).uv(uv[0],uv[1]).overlayCoords(overlay).uv2(light).normal(mat.normal(),q.nx(),q.ny(),q.nz()).endVertex();}}
                pose.popPose();
            }
        }
        void renderWeapon(PoseStack pose,MultiBufferSource buffers,int light) {
            if(!drawn||whipPose==null)return;
            pose.pushPose();toBB(pose);
            CastlevaniaWhipGeometry geo=CastlevaniaWhipGeometry.get(CastlevaniaWhipKind.LEATHER);
            VertexConsumer out=buffers.getBuffer(geo.type);
            pose.pushPose();pose.translate(palm.x,palm.y,palm.z);
            pose.mulPose(new Quaternionf().rotationTo(0,1,0,(float)axis.x,(float)axis.y,(float)axis.z));
            pose.scale((float)(1/MODEL_SCALE),(float)(1/MODEL_SCALE),(float)(1/MODEL_SCALE));
            geo.renderHandle(pose,out,light,OverlayTexture.NO_OVERLAY);pose.popPose();
            Vec3 worldPalm=worldPoint(palm);
            Vec3 root=worldPalm.add(whipPose.axis().scale(4.5/16.0));
            Vec3[] points=CastlevaniaWhipClient.corrected(whipPose,root,whipPose.axis(),CastlevaniaWhipKind.LEATHER,false);
            for(int i=0;i<points.length;i++)points[i]=localPoint(points[i]).scale(MODEL_SCALE);
            // Render the actual whip in world-sized units, independently of villager model scale.
            pose.scale((float)(1/MODEL_SCALE),(float)(1/MODEL_SCALE),(float)(1/MODEL_SCALE));
            geo.renderLash(points,localVector(whipPose.right()).normalize(),pose,out,Vec3.ZERO,light,OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }
}
