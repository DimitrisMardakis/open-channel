package dev.openchannel.compat;

import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;
import org.patryk3211.powergrid.electricity.GlobalElectricNetworks;
import org.patryk3211.powergrid.electricity.base.ElectricBehaviour;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlock;
import org.patryk3211.powergrid.electricity.sim.NetworkGraph;
import org.patryk3211.powergrid.electricity.sim.node.ICouplingNode;
import org.patryk3211.powergrid.electricity.sim.node.IElectricNode;
import org.patryk3211.powergrid.electricity.sim.node.INode;
import org.patryk3211.powergrid.electricity.sim.node.OwnedFloatingNode;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;
import org.patryk3211.powergrid.electricity.wire.IWireEndpoint;
import org.patryk3211.powergrid.electricity.wire.powercord.ICordEndpoint;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

final class PowerGridBridge {
    private static final int MOST_NODES = 8192;

    private PowerGridBridge() {}

    static Set<BlockPos> wiredTo(ServerLevel level, Collection<BlockPos> from) {
        Walk walk = new Walk(level, Set.copyOf(from));
        for (BlockPos at : from) {
            for (Direction side : Direction.values()) {
                BlockPos beside = at.relative(side);
                if (at.equals(attachedTo(level, beside))) walk.enter(beside);
            }
        }
        NetworkGraph graph = GlobalElectricNetworks.getWorldNetworks(level).globalGraph;
        int steps = 0;
        while (!walk.queue.isEmpty() && steps++ < MOST_NODES) {
            IElectricNode node = walk.queue.poll();
            graph.getConnectedNodes(node).forEach(walk::visit);
            graph.getTransmissionLineConnectedNodes(node).forEach(walk::visit);
            for (ICouplingNode coupling : graph.getCouplings(node)) coupling.coupledNodes().forEach(walk::visit);
        }
        dev.openchannel.OpenChannel.LOGGER.info("DEBUGCABLE walk from {} blocks={} nodes={} found={}", from, walk.blocks, walk.seen.size(), walk.found);
        return walk.found;
    }

    @Nullable
    private static BlockPos attachedTo(ServerLevel level, BlockPos connector) {
        BlockState state = level.getBlockState(connector);
        if (!(state.getBlock() instanceof DeviceConnectorBlock) || !state.hasProperty(BlockStateProperties.FACING)) {
            return null;
        }
        return connector.relative(state.getValue(BlockStateProperties.FACING));
    }

    private static final class Walk {
        private final ServerLevel level;
        private final Set<BlockPos> from;
        private final Set<BlockPos> blocks = new HashSet<>();
        private final Set<IElectricNode> seen = new HashSet<>();
        private final Deque<IElectricNode> queue = new ArrayDeque<>();
        private final Set<BlockPos> found = new LinkedHashSet<>();

        private Walk(ServerLevel level, Set<BlockPos> from) {
            this.level = level;
            this.from = from;
        }

        private void visit(@Nullable IElectricNode node) {
            if (node == null || !seen.add(node)) return;
            queue.add(node);
            if (node instanceof OwnedFloatingNode owned) enterOwner(owned.endpoint);
        }

        private void enterOwner(@Nullable IWireEndpoint endpoint) {
            if (endpoint instanceof BlockWireEndpoint block) {
                enter(block.getPos());
            } else if (endpoint instanceof ICordEndpoint cord) {
                if (cord.getEndpoint1() instanceof BlockWireEndpoint one) enter(one.getPos());
                if (cord.getEndpoint2() instanceof BlockWireEndpoint two) enter(two.getPos());
            }
        }

        private void enter(BlockPos at) {
            if (!blocks.add(at.immutable())) return;
            BlockPos attached = attachedTo(level, at);
            if (attached != null && !from.contains(attached)) found.add(attached.immutable());
            ElectricBehaviour electric = BlockEntityBehaviour.get(level, at, ElectricBehaviour.TYPE);
            dev.openchannel.OpenChannel.LOGGER.info("DEBUGCABLE enter {} state={} attached={} behaviour={} ext={} int={}", at, level.getBlockState(at), attached, electric == null ? null : electric.getClass().getSimpleName(), electric == null ? -1 : electric.getExternalNodes().size(), electric == null ? -1 : electric.getInternalNodes().size());
            if (electric == null) return;
            electric.getExternalNodes().forEach(this::visit);
            for (INode node : electric.getInternalNodes()) {
                if (node instanceof IElectricNode inside) visit(inside);
            }
        }
    }
}
