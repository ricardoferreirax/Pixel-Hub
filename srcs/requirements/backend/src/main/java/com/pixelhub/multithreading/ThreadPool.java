package com.pixelhub.multithreading;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

// manage reusable worker threads and bounded asynchronous task execution
public final class ThreadPool implements AutoCloseable
{
	private static final int			WORKER_COUNT = 4; // nbr of reusable worker threads
	private static final int			QUEUE_CAPACITY = 256; // max nbr of tasks waiting for execution
	static final int					MAX_PENDING_TASKS = WORKER_COUNT + QUEUE_CAPACITY; // max outstanding tasks
	private static final long			SHUTDOWN_TIMEOUT = 5; // max waiting time in seconds per shutdown attempt
	private final ThreadPoolExecutor	executor; // manages worker lifecycle, task queue and concurrent execution

	// create fixed worker pool and bounded task queue
	// start all worker threads before receiving tasks
	public ThreadPool()
	{
		this.executor = new ThreadPoolExecutor(
			WORKER_COUNT,
			WORKER_COUNT,
			0L,
			TimeUnit.MILLISECONDS,
			new ArrayBlockingQueue<>(QUEUE_CAPACITY),
			new ThreadPoolExecutor.AbortPolicy()
		);
		executor.prestartAllCoreThreads();
		System.out.println("[THREAD POOL] >> Worker threads: " + WORKER_COUNT);
		System.out.println("[THREAD POOL] >> Queue capacity: " + QUEUE_CAPACITY);
	}

	// submit task without blocking calling thread
	// return false when queue is full or executor is shutting down
	public boolean submit(Runnable task)
	{
		if (task == null)
			return (false);
		try
		{
			executor.execute(task);
			return (true);
		}
		catch (RejectedExecutionException e)
		{
			return (false);
		}
	}

	// stop accepting new tasks and allow pending tasks to finish
	// interrupt remaining workers if graceful shutdown timeout expires
	@Override
	public void close()
	{
		System.out.println("[THREAD POOL] >> Shutting down...");
		executor.shutdown();
		try
		{
			if (!executor.awaitTermination(SHUTDOWN_TIMEOUT, TimeUnit.SECONDS))
			{
				executor.shutdownNow();
				if (!executor.awaitTermination(SHUTDOWN_TIMEOUT, TimeUnit.SECONDS))
					System.err.println("[THREAD POOL ERROR] >> Workers did not terminate.");
			}
		}
		catch (InterruptedException e)
		{
			executor.shutdownNow();
			Thread.currentThread().interrupt();
		}
		if (executor.isTerminated())
			System.out.println("[THREAD POOL] >> Closed successfully.");
	}
}
