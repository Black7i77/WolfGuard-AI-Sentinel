//go:build android

package main

// #include <stdlib.h>
import "C"
import "sync"

var lock sync.Mutex
var running *engine

//export WGStart
func WGStart(fd C.int, r *C.char) C.int {
	lock.Lock()
	defer lock.Unlock()
	if running != nil {
		return 0
	}
	e, err := start(int(fd), C.GoString(r))
	if err != nil {
		return 0
	}
	running = e
	return 1
}

//export WGStop
func WGStop() {
	lock.Lock()
	defer lock.Unlock()
	if running != nil {
		running.stop()
		running = nil
	}
}

//export WGStats
func WGStats() *C.char {
	lock.Lock()
	defer lock.Unlock()
	if running == nil || running.ctx.Err() != nil {
		return C.CString("")
	}
	return C.CString(running.stats())
}

//export WGInspect
func WGInspect(cmd *C.char) *C.char {
	lock.Lock()
	defer lock.Unlock()
	if running == nil || running.ctx.Err() != nil {
		return C.CString("")
	}
	return C.CString(running.inspect(C.GoString(cmd)))
}

//export WGCheck
func WGCheck(r *C.char) C.int {
	lock.Lock()
	defer lock.Unlock()
	if running.check(C.GoString(r)) {
		return 1
	}
	return 0
}
