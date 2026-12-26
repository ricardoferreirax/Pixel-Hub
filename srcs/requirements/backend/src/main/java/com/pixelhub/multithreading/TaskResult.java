package com.pixelhub.multithreading;

import java.nio.channels.SocketChannel;

// represents result of asynchronous task
// transfer generated response from worker thread to network event loop
public final class TaskResult
{
	public final SocketChannel	socket; // identifies connection associated with completed task
	public final byte[]			response; // generated response, must not be modified after publication

	// initialize completed result using socket identity and generated response
	public TaskResult(SocketChannel socket, byte[] response)
	{
		this.socket = socket; // store socket identity of completed task
		this.response = response; // store generated response
	}
}
