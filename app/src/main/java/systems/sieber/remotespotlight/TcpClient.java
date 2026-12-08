package systems.sieber.remotespotlight;

import android.util.Log;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

class TcpClient {

    private static final String TAG = TcpClient.class.getSimpleName();
    private String SERVER_IP;
    private int SERVER_PORT;

    private String mServerMessage;

    private OnMessageReceived mMessageListener;
    private OnConnectionClosed mConnectionClosedListener;
    private OnConnectionFailed mConnectionFailedListener;

    private boolean mRun = false;
    private PrintWriter mBufferOut;
    private BufferedReader mBufferIn;

    // single worker thread so that messages are sent in the order they were queued
    // (important e.g. for MDOWN -> M|x|y -> MUP sequences when dragging)
    private final ExecutorService mSendExecutor = Executors.newSingleThreadExecutor();


    TcpClient(String _address, int _port, OnMessageReceived receivedListener, OnConnectionClosed closedListener, OnConnectionFailed failedListener) {
        SERVER_IP = _address;
        SERVER_PORT = _port;
        mMessageListener = receivedListener;
        mConnectionClosedListener = closedListener;
        mConnectionFailedListener = failedListener;
    }

    void sendMessage(final String message) {
        Runnable runnable = new Runnable() {
            @Override
            public void run() {
                if(mBufferOut != null) {
                    Log.d(TAG, "Sending: " + message);
                    mBufferOut.println(message);
                    mBufferOut.flush();
                }
            }
        };
        try {
            mSendExecutor.execute(runnable);
        } catch(RejectedExecutionException ignored) {
            // client already stopped
        }
    }

    void stopClient() {
        mRun = false;
        mSendExecutor.shutdown();

        if(mBufferOut != null) {
            mBufferOut.flush();
            mBufferOut.close();
        }

        mMessageListener = null;
        mBufferIn = null;
        mBufferOut = null;
        mServerMessage = null;
    }

    void run() throws ConnectionAbortException {

        mRun = true;
        try {
            InetAddress serverAddr = InetAddress.getByName(SERVER_IP);

            Socket socket;
            try {
                socket = new Socket(serverAddr, SERVER_PORT);
            } catch(Exception e) {
                if(mConnectionFailedListener != null)
                    mConnectionFailedListener.connectionFailed();
                return;
            }

            try {
                mBufferOut = new PrintWriter(new BufferedWriter(new OutputStreamWriter(socket.getOutputStream())), true);
                mBufferIn = new BufferedReader(new InputStreamReader(socket.getInputStream()));

                boolean authFailed = false;
                while(mRun) {
                    mServerMessage = mBufferIn.readLine();
                    Log.d(TAG, "Received: '" + mServerMessage + "'");

                    if(mServerMessage == null) {
                        mRun = false;
                        if(mConnectionClosedListener != null)
                            mConnectionClosedListener.connectionClosed(authFailed);
                    } else {
                        if(mServerMessage.equals("AUTHFAILED")) {
                            authFailed = true;
                        }
                        if(mMessageListener != null) {
                            mMessageListener.messageReceived(mServerMessage);
                        }
                    }

                }

            } catch(SocketException e) {
                // e.getMessage().equals("Socket closed") -> closed by client
                if(e.getMessage() != null && e.getMessage().equals("Software caused connection abort")) {
                    throw new ConnectionAbortException();
                }
                Log.e(TAG, "Error", e);
            } catch(Exception e) {
                Log.e(TAG, "Error", e);
            } finally {
                socket.close();
            }

        } catch(Exception e) {
            if(e instanceof ConnectionAbortException) {
                throw new ConnectionAbortException();
            }
            Log.e(TAG, "Error", e);
        }

    }

    public interface OnMessageReceived {
        void messageReceived(String message);
    }

    public interface OnConnectionClosed {
        void connectionClosed(boolean authFailed);
    }

    public interface OnConnectionFailed {
        void connectionFailed();
    }

}

class ConnectionAbortException extends SocketException { }
