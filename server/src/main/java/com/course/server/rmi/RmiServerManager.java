package com.course.server.rmi;

import com.course.common.constants.AppConstants;
import com.course.common.rmi.AdminRemoteService;
import com.course.common.rmi.ClusterNodeRemoteService;
import com.course.server.config.ServerConfig;
import com.course.server.repository.UserRepository;
import com.course.server.service.AdminService;
import com.course.server.session.SessionManager;

import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Manages the embedded Java RMI Registry and exported Remote Services for a Server Node.
 */
public class RmiServerManager {
    private static final Logger LOGGER = Logger.getLogger(RmiServerManager.class.getName());
    private static final RmiServerManager INSTANCE = new RmiServerManager();

    private Registry registry;
    private boolean createdRegistry = false;
    private ClusterNodeRemoteServiceImpl clusterServiceImpl;
    private AdminRemoteServiceImpl adminServiceImpl;
    private volatile boolean running = false;
    private int runningPort = -1;

    public RmiServerManager() {
    }

    public static RmiServerManager getInstance() {
        return INSTANCE;
    }

    public synchronized void startFromConfig(AdminService adminService, UserRepository userRepository, SessionManager sessionManager) {
        ServerConfig config = ServerConfig.getInstance();
        if (!config.isRmiEnabled()) {
            LOGGER.info("Java RMI is disabled by configuration.");
            return;
        }
        start(config.getRmiPort(), config.getRmiHostname(),
                new ClusterNodeRemoteServiceImpl(adminService, sessionManager),
                new AdminRemoteServiceImpl(adminService, userRepository));
    }

    public synchronized void start(int rmiPort, String rmiHostname,
                                   ClusterNodeRemoteServiceImpl clusterImpl,
                                   AdminRemoteServiceImpl adminImpl) {
        if (running) {
            return;
        }
        try {
            if (rmiHostname != null && !rmiHostname.isBlank()) {
                System.setProperty("java.rmi.server.hostname", rmiHostname.trim());
                LOGGER.info("Configured java.rmi.server.hostname=" + rmiHostname.trim());
            }

            try {
                this.registry = LocateRegistry.createRegistry(rmiPort);
                this.createdRegistry = true;
            } catch (RemoteException ex) {
                this.registry = LocateRegistry.getRegistry(rmiPort);
                this.createdRegistry = false;
            }

            this.clusterServiceImpl = clusterImpl;
            this.adminServiceImpl = adminImpl;

            ClusterNodeRemoteService clusterStub = (ClusterNodeRemoteService) UnicastRemoteObject.exportObject(clusterImpl, rmiPort);
            AdminRemoteService adminStub = (AdminRemoteService) UnicastRemoteObject.exportObject(adminImpl, rmiPort);

            registry.rebind(AppConstants.RMI_CLUSTER_SERVICE_NAME, clusterStub);
            registry.rebind(AppConstants.RMI_ADMIN_SERVICE_NAME, adminStub);

            this.running = true;
            this.runningPort = rmiPort;

            LOGGER.info(String.format("Java RMI Registry active on port %d (Bound: %s, %s)",
                    rmiPort, AppConstants.RMI_CLUSTER_SERVICE_NAME, AppConstants.RMI_ADMIN_SERVICE_NAME));
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to start Java RMI Server on port " + rmiPort + ": " + e.getMessage(), e);
            stop();
        }
    }

    public synchronized void stop() {
        if (registry != null) {
            try {
                registry.unbind(AppConstants.RMI_CLUSTER_SERVICE_NAME);
            } catch (Exception ignored) {
            }
            try {
                registry.unbind(AppConstants.RMI_ADMIN_SERVICE_NAME);
            } catch (Exception ignored) {
            }
        }
        if (clusterServiceImpl != null) {
            try {
                UnicastRemoteObject.unexportObject(clusterServiceImpl, true);
            } catch (Exception ignored) {
            }
            clusterServiceImpl = null;
        }
        if (adminServiceImpl != null) {
            try {
                UnicastRemoteObject.unexportObject(adminServiceImpl, true);
            } catch (Exception ignored) {
            }
            adminServiceImpl = null;
        }
        if (createdRegistry && registry != null) {
            try {
                UnicastRemoteObject.unexportObject(registry, true);
            } catch (Exception ignored) {
            }
        }
        this.registry = null;
        this.createdRegistry = false;
        this.running = false;
        this.runningPort = -1;
        LOGGER.info("Java RMI Server stopped cleanly.");
    }

    public boolean isRunning() {
        return running;
    }

    public int getRunningPort() {
        return runningPort;
    }
}
