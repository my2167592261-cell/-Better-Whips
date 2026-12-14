package com.betterwhips.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;

public final class WhipWorldRenderSpace {
    private static final ThreadLocal<ArrayDeque<EntityView>> ENTITY_VIEWS = new ThreadLocal<>();

    private record SceneView(Vec3 origin, Matrix4f projection, Matrix4f modelView) {}
    private static SceneView scene;
    private record ItemView(Player player, Capture capture) {}
    private static final ThreadLocal<ArrayDeque<ItemView>> ITEM_VIEWS=new ThreadLocal<>();
    private WhipWorldRenderSpace() {}

    static void beginFrame() { scene=null; }
    static void captureScene(RenderLevelStageEvent event) {
        if((event.getStage()!=RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS && event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) || ShaderCompat.isIrisShadowPass())return;
        if(!ShaderCompat.isShaderPackInUse() || event.getPoseStack()==null)return;
        scene=new SceneView(event.getCamera().getPosition(),new Matrix4f(event.getProjectionMatrix()),
                new Matrix4f(RenderSystem.getModelViewMatrix()).mul(event.getPoseStack().last().pose()));
    }
    static WhipRenderContext.Scope itemView(Player player, boolean firstPerson) {
        boolean active=player!=null&&firstPerson&&!ShaderCompat.isIrisShadowPass();
        Camera camera=Minecraft.getInstance().gameRenderer.getMainCamera();
        ArrayDeque<ItemView> q=ITEM_VIEWS.get();if(q==null){q=new ArrayDeque<>();ITEM_VIEWS.set(q);}
        q.push(new ItemView(active?player:null,active?resolve(player,camera,true):null));
        return ()->{var stack=ITEM_VIEWS.get();if(stack!=null){stack.pop();if(stack.isEmpty())ITEM_VIEWS.remove();}};
    }
    static Capture currentItemView() {var q=ITEM_VIEWS.get();return q==null||q.isEmpty()?null:q.peek().capture;}
    private static boolean validMatrix(Matrix4f m){float d=m.determinant();return m.isFinite()&&Float.isFinite(d)&&Math.abs(d)>1e-8f;}
    private static boolean centeredPerspective(Matrix4f m){
        return m.isFinite()&&m.m00()>0&&m.m11()>0&&Math.abs(m.m23()+1)<1e-4f&&Math.abs(m.m33())<1e-4f
                &&Math.abs(m.m20())<1e-4f&&Math.abs(m.m21())<1e-4f&&Math.abs(m.m01())<1e-4f&&Math.abs(m.m10())<1e-4f;
    }
    private static Capture projectedHand(Camera camera){

        SceneView v=scene;
        if(!WhipRenderDiagnostics.inFrame()||v==null||!v.origin.equals(camera.getPosition())||!ShaderCompat.isShaderPackInUse())return null;
        Matrix4f actual=RenderSystem.getProjectionMatrix(),hand=RenderSystem.getModelViewMatrix();
        if(!centeredPerspective(v.projection)||!centeredPerspective(actual)||!validMatrix(hand)||!validMatrix(v.modelView))return null;
        float sx=v.projection.m00()/actual.m00(),sy=v.projection.m11()/actual.m11();
        if(!Float.isFinite(sx)||!Float.isFinite(sy)||sx<.1f||sx>10||sy<.1f||sy>10)return null;
        Matrix4f worldToVertex=new Matrix4f(hand).invert().mul(new Matrix4f().scaling(sx,sy,1)).mul(v.modelView);
        if(!validMatrix(worldToVertex))return null;
        return new WorldView(v.origin,worldToVertex,new Matrix4f(worldToVertex).invert());
    }

    public static PoseStack pose(RenderLevelStageEvent event) {
        PoseStack supplied = event.getPoseStack();
        return supplied != null ? supplied : new PoseStack();
    }

    public static void beginEntity(Player player, double cameraX, double cameraY, double cameraZ, PoseStack pose) {
        ArrayDeque<EntityView> views = ENTITY_VIEWS.get();
        if (views == null) {
            views = new ArrayDeque<>();
            ENTITY_VIEWS.set(views);
        }

        views.push(player == null ? new EntityView(null, null, null)
                : new EntityView(player, new Vec3(cameraX, cameraY, cameraZ), new Matrix4f(pose.last().pose())));
    }

    public static void endEntity() {
        ArrayDeque<EntityView> views = ENTITY_VIEWS.get();
        if (views != null) {
            views.pop();
            if (views.isEmpty()) ENTITY_VIEWS.remove();
        }
    }

    static Player currentHolder() {
        var views = ENTITY_VIEWS.get();
        var view = views == null ? null : views.peek();
        return view == null ? null : view.player;
    }

    static Capture capture(Player player, Camera camera, boolean firstPerson) {
        var items=ITEM_VIEWS.get();var item=items==null?null:items.peek();
        if(firstPerson&&item!=null&&item.player==player)return item.capture;
        return resolve(player,camera,firstPerson);
    }
    private static Capture resolve(Player player,Camera camera,boolean firstPerson){
        if(ShaderCompat.isIrisShadowPass())return null;
        ArrayDeque<EntityView> views=ENTITY_VIEWS.get();EntityView view=views!=null?views.peek():null;

        if(view!=null&&view.player==player){Capture measured=view.capture();if(measured!=null){if(firstPerson)WhipRenderDiagnostics.end(WhipRenderDiagnostics.Kind.HAND_ENTITY_VIEW,WhipRenderDiagnostics.start());return measured;}}
        if(!firstPerson)return null;
        long started=WhipRenderDiagnostics.start();
        Capture measured=projectedHand(camera);
        Capture result=measured!=null?measured:new HandView(camera,camera.getPosition());
        WhipRenderDiagnostics.end(measured!=null?WhipRenderDiagnostics.Kind.HAND_MATRIX_MEASURED:WhipRenderDiagnostics.Kind.HAND_MATRIX_FALLBACK,started);
        return result;
    }

    interface Capture {
        Vec3 toWorld(Vec3 vertexPoint);
        Vec3 toVertex(Vec3 worldPoint);

        void toVertex(double x,double y,double z,Vector3f dest);
    }

    private static final class EntityView {
        private final Player player;
        private final Vec3 origin;
        private final Matrix4f worldToVertex;
        private WorldView capture;

        private EntityView(Player player, Vec3 origin, Matrix4f worldToVertex) {
            this.player = player;
            this.origin = origin;
            this.worldToVertex = worldToVertex;
        }

        private Capture capture() {
            if (capture == null) {
                float det = worldToVertex.determinant();
                if (!Float.isFinite(det) || Math.abs(det) < 1.0E-8F) return null;
                capture = new WorldView(origin, worldToVertex, new Matrix4f(worldToVertex).invert());
            }
            return capture;
        }
    }

    private record WorldView(Vec3 origin, Matrix4f worldToVertex, Matrix4f vertexToWorld) implements Capture {
        @Override
        public Vec3 toWorld(Vec3 vertexPoint) {
            return origin.add(transform(vertexToWorld, vertexPoint));
        }

        @Override
        public Vec3 toVertex(Vec3 worldPoint) {
            return transform(worldToVertex, worldPoint.subtract(origin));
        }

        @Override
        public void toVertex(double x,double y,double z,Vector3f dest) {
            worldToVertex.transformPosition(dest.set((float)(x-origin.x),(float)(y-origin.y),(float)(z-origin.z)));
        }

        private static Vec3 transform(Matrix4f matrix, Vec3 point) {
            Vector3f result = matrix.transformPosition(point.toVector3f());
            return new Vec3(result.x, result.y, result.z);
        }
    }

    private static final class HandView implements Capture {
        private final Vec3 origin;
        private final Quaternionf cameraToWorld, worldToCamera;
        private final float scale;
        private HandView(Camera camera, Vec3 origin) {
            this.origin=origin;
            cameraToWorld=WhipFirstPersonFov.viewToWorldRotation(camera);
            worldToCamera=new Quaternionf(cameraToWorld).conjugate();
            scale=WhipFirstPersonFov.projectionScale();
        }
        @Override
        public Vec3 toWorld(Vec3 vertexPoint) {

            Vector3f relative=vertexPoint.toVector3f().rotate(cameraToWorld);
            if (!(Math.abs(scale-1.0F)<=WhipFirstPersonFov.EPSILON || Math.abs(scale)<1.0E-6F)) {
                relative.rotate(worldToCamera);
                relative.x/=scale;
                relative.y/=scale;
                relative.rotate(cameraToWorld);
            }
            return origin.add(relative.x,relative.y,relative.z);
        }
        @Override
        public Vec3 toVertex(Vec3 worldPoint) {
            Vector3f view=new Vector3f();
            toVertex(worldPoint.x,worldPoint.y,worldPoint.z,view);
            return new Vec3(view.x,view.y,view.z);
        }
        @Override
        public void toVertex(double x,double y,double z,Vector3f dest) {
            dest.set((float)(x-origin.x),(float)(y-origin.y),(float)(z-origin.z)).rotate(worldToCamera);
            dest.x*=scale;dest.y*=scale;
        }
    }
}
