package com.pixelhub.multithreading;

import com.pixelhub.http.HttpRequest;
import com.pixelhub.http.HttpResponse;
import com.pixelhub.http.HttpRouter;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.util.ArrayDeque;

// submit http tasks and transfer completed responses to network event loop
// workers never access or modify client objects
public final class TaskManager implements AutoCloseable
{
	private final ThreadPool				threadPool; // executes asynchronous operations
	private final Selector					selector; // wakes event loop when result becomes available
	private final ArrayDeque<TaskResult>	results; // completed results protected by synchronized blocks
	private final long						processingTimeout; // max time allowed for queueing and processing
	private int								pendingTasks; // accepted tasks whose results have not been consumed
	private boolean							acceptingResults; // whether workers can publish results, protected by results monitor

	// initialize worker pool, result queue and asynchronous processing deadline
	public TaskManager(Selector selector, long processingTimeout)
	{
		this.selector = selector;
		this.processingTimeout = processingTimeout;
		this.results = new ArrayDeque<>();
		this.pendingTasks = 0;
		this.acceptingResults = true;
		this.threadPool = new ThreadPool();
	}

	// submit complete http request to workers without blocking event loop
	// skip expired queued tasks and publish result without accessing client state
	public boolean submit(HttpRequest request, SocketChannel socket, long startedAt)
	{
		Runnable task;

		if (pendingTasks >= ThreadPool.MAX_PENDING_TASKS)
			return (false);
		task = new Runnable()
		{
			// execute request inside worker thread and publish completed response
			@Override
			public void run()
			{
				byte[] response;

				try
				{
					if (System.nanoTime() - startedAt >= processingTimeout)
						response = HttpResponse.errorResponse(503);
					else
						response = HttpRouter.route(request);
				}
				catch (RuntimeException e)
				{
					System.err.println("[WORKER ERROR] >> " + e.getMessage());
					response = HttpResponse.errorResponse(500);
				}
				finally
				{
					request.body = null;
				}
				synchronized (results)
				{
					if (!acceptingResults)
						return;
					results.addLast(new TaskResult(socket, response));
					selector.wakeup();
				}
			}
		};
		if (!threadPool.submit(task))
			return (false);
		pendingTasks++;
		return (true);
	}

	// remove first completed result without waiting for unfinished tasks
	// decrement pending task count even if associated client has disconnected
	public TaskResult poll()
	{
		TaskResult result;

		synchronized (results)
		{
			result = results.pollFirst();
		}
		if (result != null)
			pendingTasks--;
		return (result);
	}

	// prevent further result publication and discard completed responses
	// stop worker threads without holding result queue monitor
	@Override
	public void close()
	{
		synchronized (results)
		{
			acceptingResults = false;
			results.clear();
		}
		threadPool.close();
		pendingTasks = 0;
	}
}
