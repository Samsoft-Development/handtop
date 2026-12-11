/* Changed by HandTop: SEM_UNDO (sysvipc_sem_*undo*, sysvipc_sem_wake_waiters and their callers).
 * Processes that end give back what they took with SEM_UNDO, as with the kernel; Audacity relies
 * on it to tell whether another Audacity is running.  */
#include "sysvipc_internal.h"

#include "tracee/reg.h"
#include "tracee/mem.h"

#include <sys/errno.h> /* E* */
#include <string.h> /* memset */
#include <assert.h> /* assert */

#define SYSVIPC_MAX_SEMS 512
#define SYSVIPC_MAX_NSEMS 512
#define SYSVIPC_MAX_NSOPS 512
#define SYSVIPC_MAX_SEMVAL 0x7000
/* Largest SEM_UNDO adjustment (SEMAEM in Linux, which equals SEMVMX).  */
#define SYSVIPC_MAX_SEMADJ SYSVIPC_MAX_SEMVAL

static int sysvipc_sem_check(struct SysVIpcConfig *config, struct SysVIpcSemaphore *semaphore, char *out_wait_type);

/**
 * Wakes the tracees whose semop on the set at @semaphore_index can complete now, except
 * @except's (Linux's do_smart_update).
 */
static void sysvipc_sem_wake_waiters(struct SysVIpcNamespace *ipc_namespace, size_t semaphore_index, struct SysVIpcConfig *except)
{
	struct SysVIpcSemaphore *semaphore = &ipc_namespace->semaphores[semaphore_index];
	Tracee *other_tracee;
	struct SysVIpcConfig *other_config;
	SYSVIPC_FOREACH_TRACEE(other_tracee, other_config, ipc_namespace) {
		if (
				other_config != except &&
				other_config->wait_reason == WR_WAIT_SEMOP &&
				other_config->waiting_object_index == semaphore_index) {
			int other_semop_status = sysvipc_sem_check(other_config, semaphore, NULL);
			if (other_semop_status != 1) {
				TALLOC_FREE(other_config->semop_sops);
				sysvipc_wake_tracee(other_tracee, other_config, other_semop_status);
			}
		}
	}
}

/**
 * Talloc destructor of a process's SEM_UNDO adjustments, run when the process ends: adds them
 * back to the semaphores, kept within 0..SYSVIPC_MAX_SEMVAL as Linux does, and wakes the
 * tracees this lets go on.
 */
static int sysvipc_sem_undo_destructor(struct SysVIpcSemUndo *undo)
{
	LIST_REMOVE(undo, link_semaphore);
	LIST_REMOVE(undo, link_process);

	struct SysVIpcSemaphore *semaphore = &undo->ipc_namespace->semaphores[undo->semaphore_index];
	bool changed = false;
	for (int i = 0; i < semaphore->nsems; i++) {
		if (undo->adj[i] == 0) {
			continue;
		}
		int new_value = (int) semaphore->sems[i] + undo->adj[i];
		if (new_value < 0) {
			new_value = 0;
		} else if (new_value > SYSVIPC_MAX_SEMVAL) {
			new_value = SYSVIPC_MAX_SEMVAL;
		}
		semaphore->sems[i] = new_value;
		changed = true;
	}
	if (changed) {
		sysvipc_sem_wake_waiters(undo->ipc_namespace, undo->semaphore_index, NULL);
	}
	return 0;
}

/** Frees @undo without applying it: its set or its namespace is gone.  */
static void sysvipc_sem_drop_undo(struct SysVIpcSemUndo *undo)
{
	LIST_REMOVE(undo, link_semaphore);
	LIST_REMOVE(undo, link_process);
	talloc_set_destructor(undo, NULL);
	talloc_free(undo);
}

/** Drops every SEM_UNDO adjustment held for @semaphore (when it is removed).  */
static void sysvipc_sem_drop_undos(struct SysVIpcSemaphore *semaphore)
{
	while (!LIST_EMPTY(semaphore->undos)) {
		sysvipc_sem_drop_undo(LIST_FIRST(semaphore->undos));
	}
}

/**
 * The SEM_UNDO adjustments that @config's process holds for the set at @semaphore_index,
 * created (all zero) if it has none yet.  NULL if out of memory.
 */
static struct SysVIpcSemUndo *sysvipc_sem_get_undo(struct SysVIpcConfig *config, size_t semaphore_index)
{
	struct SysVIpcProcess *process = config->process;
	struct SysVIpcSemUndo *undo;
	LIST_FOREACH(undo, &process->sem_undos, link_process) {
		if (undo->ipc_namespace == config->ipc_namespace && undo->semaphore_index == semaphore_index) {
			return undo;
		}
	}

	struct SysVIpcSemaphore *semaphore = &config->ipc_namespace->semaphores[semaphore_index];
	undo = talloc_zero(process, struct SysVIpcSemUndo);
	if (undo == NULL) {
		return NULL;
	}
	undo->adj = talloc_zero_array(undo, int, semaphore->nsems);
	if (undo->adj == NULL) {
		talloc_free(undo);
		return NULL;
	}
	undo->ipc_namespace = config->ipc_namespace;
	undo->semaphore_index = semaphore_index;
	LIST_INSERT_HEAD(semaphore->undos, undo, link_semaphore);
	LIST_INSERT_HEAD(&process->sem_undos, undo, link_process);
	talloc_set_destructor(undo, sysvipc_sem_undo_destructor);
	return undo;
}

/**
 * Drops the SEM_UNDO adjustments still pending when @ipc_namespace goes away: there is
 * nothing left to apply them to.  Called from the namespace's talloc destructor.
 */
void sysvipc_sem_namespace_destructor(struct SysVIpcNamespace *ipc_namespace)
{
	struct SysVIpcSemaphore *semaphores = ipc_namespace->semaphores;
	size_t num_semaphores = talloc_array_length(semaphores);
	for (size_t i = 0; i < num_semaphores; i++) {
		if (semaphores[i].valid) {
			sysvipc_sem_drop_undos(&semaphores[i]);
		}
	}
}

int sysvipc_semget(Tracee *tracee, struct SysVIpcConfig *config) {
	word_t semaphore_id = peek_reg(tracee, CURRENT, SYSARG_1);
	int nsems = peek_reg(tracee, CURRENT, SYSARG_2);
	int semflg = peek_reg(tracee, CURRENT, SYSARG_3);

	if (nsems <= 0 || nsems > SYSVIPC_MAX_NSEMS) {
		return -EINVAL;
	}

	struct SysVIpcSemaphore *semaphores = config->ipc_namespace->semaphores;
	size_t unused_slot = 0;
	size_t semaphore_index = 0;
	size_t num_semaphores = talloc_array_length(semaphores);
	bool found_unused_slot = false;
	bool found_semaphore = false;
	for (; semaphore_index < num_semaphores; semaphore_index++) {
		if (semaphores[semaphore_index].valid) {
			if(semaphore_id != IPC_PRIVATE && semaphores[semaphore_index].key == (int32_t) semaphore_id) {
				found_semaphore = true;
				break;
			}
		} else if (!found_unused_slot) {
			unused_slot = semaphore_index;
			found_unused_slot = true;
		}
	}
	struct SysVIpcSemaphore *semaphore = NULL;
	if (!found_semaphore) {
		if (!(semflg & IPC_CREAT)) {
			return -ENOENT;
		}
		if (found_unused_slot) {
			semaphore_index = unused_slot;
		} else {
			if (num_semaphores >= SYSVIPC_MAX_SEMS) {
				return -ENOSPC;
			}
			semaphore_index = num_semaphores;
			config->ipc_namespace->semaphores = semaphores = talloc_realloc(config->ipc_namespace, semaphores, struct SysVIpcSemaphore, num_semaphores + 1);
			memset(&semaphores[semaphore_index], 0, sizeof(semaphores[semaphore_index]));
		}
		semaphore = &semaphores[semaphore_index];
		semaphore->key = semaphore_id;
		semaphore->valid = true;
		semaphore->sems = talloc_array(config->ipc_namespace, uint16_t, nsems);
		memset(semaphore->sems, 0, nsems * sizeof(uint16_t));
		semaphore->nsems = nsems;
		semaphore->undos = talloc_zero(config->ipc_namespace, struct SysVIpcSemUndos);
	} else {
		if ((semflg & IPC_CREAT) && (semflg & IPC_EXCL)) {
			return -EEXIST;
		}
		semaphore = &semaphores[semaphore_index];
		if (semaphore->nsems < nsems) {
			return -EINVAL;
		}
	}
	return (semaphore_index + 1) | (semaphore->generation << 12);
}

/**
 * Check/execute semops of given tracee
 *
 * Returns 1 if tracee should still wait, otherwise
 * returns result semop syscall shall return
 *
 * If out_wait_type is non-NULL when semaphore waits
 * 'n' or 'z' is written to indicate this semaphore
 * is counted for GETNCNT/GETZCNT.
 */
static int sysvipc_sem_check(struct SysVIpcConfig *config, struct SysVIpcSemaphore *semaphore, char *out_wait_type) {
	assert(config->wait_reason == WR_WAIT_SEMOP);

	size_t nsops = talloc_array_length(config->semop_sops);
	uint16_t new_sems[semaphore->nsems];
	memcpy(new_sems, semaphore->sems, semaphore->nsems * sizeof(uint16_t));

	for (size_t i = 0; i < nsops; i++) {
		int op = config->semop_sops[i].sem_op;
		size_t sem_num = config->semop_sops[i].sem_num;
		if (op == 0) {
			if (new_sems[sem_num]) {
				if (config->semop_sops[i].sem_flg & IPC_NOWAIT) {
					return -EAGAIN;
				}
				if (out_wait_type != NULL) *out_wait_type = 'z';
				return 1;
			}
		} else {
			int new_value = (int)new_sems[sem_num] + op;
			if (new_value < 0) {
				if (config->semop_sops[i].sem_flg & IPC_NOWAIT) {
					return -EAGAIN;
				}
				if (out_wait_type != NULL) *out_wait_type = 'n';
				return 1;
			}
			if (new_value > SYSVIPC_MAX_SEMVAL) {
				return -ERANGE;
			}
			new_sems[sem_num] = new_value;
		}
	}

	/* The operations go through: the process takes note of what it must give back, when it
	 * ends, for those made with SEM_UNDO.  */
	bool any_undo = false;
	for (size_t i = 0; i < nsops; i++) {
		if ((config->semop_sops[i].sem_flg & SYSVIPC_SEM_UNDO) && config->semop_sops[i].sem_op != 0) {
			any_undo = true;
		}
	}
	if (any_undo) {
		struct SysVIpcSemUndo *undo = sysvipc_sem_get_undo(config, config->waiting_object_index);
		if (undo == NULL) {
			return -ENOMEM;
		}
		int new_adj[semaphore->nsems];
		memcpy(new_adj, undo->adj, semaphore->nsems * sizeof(int));
		for (size_t i = 0; i < nsops; i++) {
			if (config->semop_sops[i].sem_flg & SYSVIPC_SEM_UNDO) {
				size_t sem_num = config->semop_sops[i].sem_num;
				new_adj[sem_num] -= config->semop_sops[i].sem_op;
				if (new_adj[sem_num] < -SYSVIPC_MAX_SEMADJ || new_adj[sem_num] > SYSVIPC_MAX_SEMADJ) {
					return -ERANGE;
				}
			}
		}
		memcpy(undo->adj, new_adj, semaphore->nsems * sizeof(int));
	}

	memcpy(semaphore->sems, new_sems, semaphore->nsems * sizeof(uint16_t));

	return 0;
}

int sysvipc_semop(Tracee *tracee, struct SysVIpcConfig *config)
{
	/** Lookup semaphore */
	size_t semaphore_index;
	struct SysVIpcSemaphore *semaphore;
	LOOKUP_IPC_OBJECT(semaphore_index, semaphore, config->ipc_namespace->semaphores)

	/** Read and check arguments */
	word_t sops_ptr = peek_reg(tracee, CURRENT, SYSARG_2);
	size_t nsops = peek_reg(tracee, CURRENT, SYSARG_3);

	if (nsops > SYSVIPC_MAX_NSOPS) {
		return -E2BIG;
	}

	if (nsops == 0) {
		return -EINVAL;
	}

	struct SysVIpcSembuf *sops = talloc_array(config, struct SysVIpcSembuf, nsops);
	int status = read_data(tracee, sops, sops_ptr, sizeof(struct SysVIpcSembuf) * nsops);
	if (status < 0) {
		talloc_free(sops);
		return status;
	}

	for (size_t i = 0; i < nsops; i++) {
		if (sops[i].sem_num < 0 || sops[i].sem_num >= semaphore->nsems) {
			talloc_free(sops);
			return -EFBIG;
		}
	}

	config->wait_reason = WR_WAIT_SEMOP;
	config->waiting_object_index = semaphore_index;
	config->semop_sops = sops;
	int this_semop_status = sysvipc_sem_check(config, semaphore, NULL);

	sysvipc_sem_wake_waiters(config->ipc_namespace, semaphore_index, config);

	if (this_semop_status == 1) {
		assert(config->wait_reason == WR_WAIT_SEMOP);
		return 0;
	} else {
		TALLOC_FREE(config->semop_sops);
		config->wait_reason = WR_NOT_WAITING;
		return this_semop_status;
	}
}

void sysvipc_semop_timedout(Tracee *tracee, struct SysVIpcConfig *config) {
	(void) tracee;

	TALLOC_FREE(config->semop_sops);
	config->wait_reason = WR_NOT_WAITING;
}

int sysvipc_semctl(Tracee *tracee, struct SysVIpcConfig *config) {
	/** Lookup semaphore */
	size_t semaphore_index;
	struct SysVIpcSemaphore *semaphore;
	LOOKUP_IPC_OBJECT(semaphore_index, semaphore, config->ipc_namespace->semaphores)

	int semnum = peek_reg(tracee, CURRENT, SYSARG_2);
	int cmd = peek_reg(tracee, CURRENT, SYSARG_3);
	word_t cmdarg = peek_reg(tracee, CURRENT, SYSARG_4);
	
	switch (cmd & ~SYSVIPC_IPC_64) {
	case SYSVIPC_GETVAL:
	{
		if (semnum < 0 || semnum >= semaphore->nsems) return -EINVAL;
		return semaphore->sems[semnum];
	}
	case SYSVIPC_SETVAL:
	{
		if (cmdarg > SYSVIPC_MAX_SEMVAL) return -ERANGE;
		if (semnum < 0 || semnum >= semaphore->nsems) return -EINVAL;
		semaphore->sems[semnum] = cmdarg;
		/* As in Linux, a value set by hand drops what processes would give back.  */
		struct SysVIpcSemUndo *undo;
		LIST_FOREACH(undo, semaphore->undos, link_semaphore) {
			undo->adj[semnum] = 0;
		}
		return 0;
	}
	case SYSVIPC_GETALL:
	{
		int status = write_data(tracee, cmdarg, semaphore->sems, semaphore->nsems * sizeof(uint16_t));
		if (status < 0) return status;
		return 0;
	}
	case IPC_RMID:
	{
		Tracee *waiting_tracee;
		struct SysVIpcConfig *waiting_config;
		SYSVIPC_FOREACH_TRACEE(waiting_tracee, waiting_config, config->ipc_namespace) {
			if (
					waiting_config->wait_reason == WR_WAIT_SEMOP &&
					waiting_config->waiting_object_index == semaphore_index
			   ) {
				sysvipc_wake_tracee(waiting_tracee, waiting_config, -EIDRM);
			}
		}

		sysvipc_sem_drop_undos(semaphore);
		TALLOC_FREE(semaphore->undos);
		semaphore->valid = false;
		semaphore->generation++;
		TALLOC_FREE(semaphore->sems);
		return 0;
	}
#if 0
	case IPC_STAT:
	{
		int status = write_data(tracee, buf, &queue->stats, sizeof(struct msqid_ds));
		if (status < 0) return status;
		return 0;
	}
#endif
	case SYSVIPC_IPC_INFO:
	case SYSVIPC_SEM_INFO:
	{
		struct SysVIpcSeminfo info = {
		// semmap
		.semmni = SYSVIPC_MAX_SEMS,
		.semmns = SYSVIPC_MAX_SEMS * SYSVIPC_MAX_NSEMS,
		// semmnu
		.semmsl = SYSVIPC_MAX_NSEMS,
		.semopm = SYSVIPC_MAX_NSOPS,
		// semume
		// semusz
		.semvmx = SYSVIPC_MAX_SEMVAL
		// semaem
		};
		if (cmd == SYSVIPC_SEM_INFO) {
			struct SysVIpcSemaphore *semaphores = config->ipc_namespace->semaphores;
			size_t num_semaphores = talloc_array_length(semaphores);
			info.semusz = num_semaphores;
			info.semaem = 0;
			for (size_t i = 0; i < num_semaphores; i++) {
				info.semaem += semaphores[i].nsems;
			}
		}
		int status = write_data(tracee, cmdarg, &info, sizeof(info));
		if (status < 0) return status;
		return 0;
	}
	default:
		return -EINVAL;
	}
}
